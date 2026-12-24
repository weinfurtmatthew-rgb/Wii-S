package app.wiis.emulator

import android.app.ActivityManager
import android.app.ActivityOptions
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri

sealed interface LaunchResult {
    data class Launched(val emulator: EmulatorDef, val packageName: String) : LaunchResult
    data class NotInstalled(val emulator: EmulatorDef) : LaunchResult
    data class NoEmulatorForSystem(val systemId: String) : LaunchResult
    data class NeedsFilePath(val emulator: EmulatorDef) : LaunchResult
    data class Failed(val emulator: EmulatorDef?, val reason: String) : LaunchResult
}

class EmulatorLauncher(
    private val context: Context,
    private val registry: EmulatorRegistry,
    /** Where started games are remembered; without it every start is a new one. */
    private val openGames: OpenGames? = null,
    /** Ends a package's background process. A test records it; Android has no way to ask afterwards. */
    private val killBackground: (String) -> Unit = { context.getSystemService(ActivityManager::class.java).killBackgroundProcesses(it) },
) {

    private val pm: PackageManager get() = context.packageManager

    /** First target whose package is installed and whose activity resolves. */
    fun installedTarget(def: EmulatorDef): Target? = def.targets.firstOrNull { t ->
        runCatching { pm.getActivityInfo(ComponentName(t.`package`, t.activity), 0) }.isSuccess
    }

    fun choicesFor(systemId: String): List<EmulatorChoice> = registry.system(systemId)?.emulators.orEmpty()

    /** A launch that is built and checked but not yet started: [prepare] makes it, [start] fires it. */
    class Ready(
        val emulator: EmulatorDef,
        val packageName: String,
        val spec: IntentSpec,
        val kind: StartKind = StartKind.New,
        val gameKey: String = "",
        val vars: Map<String, String> = emptyMap(),
    )

    /** The outcome of [prepare]: ready to [start], or the refusal [launch] would have returned. */
    sealed interface Prepared {
        class Go(val ready: Ready) : Prepared
        class Refused(val result: LaunchResult) : Prepared
    }

    /**
     * Everything a launch needs before the activity starts: the emulator, its installed target and the intent. Fast and it
     * starts nothing, so a launch animation can learn of a refusal (not installed, needs a file path, bad template) early.
     * May read the ROM's first line, so call it off the main thread.
     * With no [choice], an open game goes back to the emulator it is open in.
     */
    fun prepare(game: Game, choice: EmulatorChoice? = null, startOver: Boolean = false): Prepared {
        val pick = choice
            ?: openRecord(game, null)?.let { EmulatorChoice(it.emulator, it.vars) }
            ?: choicesFor(game.systemId).firstOrNull { c -> registry.emulator(c.emulator)?.let(::installedTarget) != null }
            ?: choicesFor(game.systemId).firstOrNull()
            ?: return Prepared.Refused(LaunchResult.NoEmulatorForSystem(game.systemId))
        val def = registry.emulator(pick.emulator) ?: return Prepared.Refused(LaunchResult.Failed(null, "Unknown emulator '${pick.emulator}'"))
        // The package the game is open in, even if one the registry prefers has been installed since.
        val openIn = openRecord(game, pick)?.packageName
        val target = def.targets.filter { it.`package` == openIn }.let { open -> installedTarget(def.copy(targets = open)) }
            ?: installedTarget(def) ?: return Prepared.Refused(LaunchResult.NotInstalled(def))

        val rom = RomVars(
            uri = game.uri,
            path = SafPaths.documentIdToPath(game.authority, game.documentId),
            name = game.title,
            contents = { readFirstLine(Uri.parse(game.uri)) },
        )
        val spec = when (val r = IntentSpecBuilder.build(def, target, pick, rom)) {
            is BuildResult.Ok -> r.spec
            is BuildResult.MissingValue ->
                return Prepared.Refused(
                    if (r.variable == "rom.path") LaunchResult.NeedsFilePath(def)
                    else LaunchResult.Failed(def, "Missing value for {${r.variable}}"),
                )
            is BuildResult.BadTemplate -> return Prepared.Refused(LaunchResult.Failed(def, r.message))
        }
        val kind = openGames?.let { plan(spec.signature(), it.record(spec.packageName), it.bootCount(), it.updateTime(spec.packageName), startOver) }
            ?: if (startOver) StartKind.StartOver else StartKind.New
        return Prepared.Go(Ready(def, target.`package`, spec, kind, game.stableKey, pick.vars))
    }

    /** The open record for [game] that [choice] (null: any) would go back into. */
    private fun openRecord(game: Game, choice: EmulatorChoice?): OpenRecord? {
        val open = openGames ?: return null
        val record = open.open.value[game.stableKey] ?: return null
        if (choice == null) return record.takeIf { registry.emulator(it.emulator) != null }
        return record.takeIf { it.emulator == choice.emulator && it.vars == choice.vars }
    }

    /** True when starting [game] goes back into it rather than starting it: no launch animation then. */
    fun continues(game: Game, choice: EmulatorChoice? = null): Boolean = openRecord(game, choice) != null

    /**
     * Starts a prepared launch on [displayId]. With [animated] the emulator's window opens with no
     * transition of its own (a zero-length one), so it appears under the launch animation's black.
     * A Continue that Android refuses is tried once more as a new start.
     */
    fun start(ready: Ready, displayId: Int = 0, animated: Boolean = false): LaunchResult {
        val options = if (animated) ActivityOptions.makeCustomAnimation(context, 0, 0) else ActivityOptions.makeBasic()
        options.setLaunchDisplayId(displayId)
        var kind = ready.kind
        if (kind == StartKind.Continue) {
            val result = continueIntent(ready)?.let { fire(ready, it, options) }
            if (result is LaunchResult.Launched) return result
            kind = StartKind.New
        }
        if (kind == StartKind.StartOver || ready.emulator.closeToSwitch) close(ready.packageName)
        return fire(ready, ready.spec.toIntent(kind), options)
    }

    /** The intent that goes back into the open game; null when a "front" emulator has no launcher activity. */
    private fun continueIntent(ready: Ready): Intent? {
        val intent = if (ready.emulator.resume == "front") {
            pm.getLaunchIntentForPackage(ready.packageName)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        } else {
            ready.spec.toIntent(StartKind.Continue)
        }
        if (openGames?.record(ready.packageName)?.openedAsApp == true) intent?.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        return intent
    }

    /** Closes the emulator's background process, so what it is sent next boots from the beginning. */
    private fun close(packageName: String) {
        try {
            killBackground(packageName)
        } catch (_: SecurityException) {
            // Refused: the start still goes ahead.
        }
    }

    private fun fire(ready: Ready, intent: Intent, options: ActivityOptions): LaunchResult {
        val def = ready.emulator
        return try {
            context.startActivity(intent, options.toBundle())
            openGames?.let { open ->
                open.save(
                    OpenRecord(
                        packageName = ready.packageName,
                        gameKey = ready.gameKey,
                        signature = ready.spec.signature(),
                        emulator = def.id,
                        vars = ready.vars,
                        bootCount = open.bootCount(),
                        updateTime = open.updateTime(ready.packageName) ?: 0L,
                        startedAtMillis = System.currentTimeMillis(),
                    ),
                )
            }
            LaunchResult.Launched(def, ready.packageName)
        } catch (e: ActivityNotFoundException) {
            LaunchResult.Failed(def, "Activity not found: ${ready.spec.packageName}/${ready.spec.activity}")
        } catch (e: SecurityException) {
            LaunchResult.Failed(def, "Emulator refused the launch: ${e.message}")
        } catch (e: Exception) {
            LaunchResult.Failed(def, "Couldn't open it${e.message?.let { ": $it" } ?: ""}")
        }
    }

    /** [prepare] then [start], as one call (a launch with no animation). */
    fun launch(game: Game, choice: EmulatorChoice? = null, displayId: Int = 0, startOver: Boolean = false): LaunchResult =
        when (val p = prepare(game, choice, startOver)) {
            is Prepared.Refused -> p.result
            is Prepared.Go -> start(p.ready, displayId, animated = false)
        }

    private fun readFirstLine(uri: Uri): String? = runCatching {
        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readLine() }
    }.getOrNull()
}

/** The launch as a new start; a Continue never clears the task, a Start over always does. */
fun IntentSpec.toIntent(kind: StartKind = StartKind.New): Intent = Intent().apply {
    component = ComponentName(packageName, activity)
    this@toIntent.action?.let { action = it }
    this@toIntent.category?.let { addCategory(it) }
    this@toIntent.data?.let { data = Uri.parse(it) }
    this@toIntent.extras.forEach { (k, v) -> putExtra(k, v) }
    this@toIntent.boolExtras.forEach { (k, v) -> putExtra(k, v) }
    this@toIntent.intExtras.forEach { (k, v) -> putExtra(k, v) }
    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (kind == StartKind.StartOver || (kind == StartKind.New && clearTask)) addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
    if (kind == StartKind.StartOver || (kind == StartKind.New && clearTop)) addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
    if (grantUris.isNotEmpty()) {
        val clip = ClipData.newRawUri("rom", Uri.parse(grantUris.first()))
        grantUris.drop(1).forEach { clip.addItem(ClipData.Item(Uri.parse(it))) }
        clipData = clip
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
    }
}
