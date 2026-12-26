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
        /** The URI in [spec]: the game's, or for a Continue the one it was started with. */
        val uri: String = "",
        /** Set when [uri] is from before the ROM folder was picked again: the new start with the game's URI. */
        val anew: Ready? = null,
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
        val open = openRecord(game, pick)
        val openIn = open?.packageName
        val target = def.targets.filter { it.`package` == openIn }.let { open -> installedTarget(def.copy(targets = open)) }
            ?: installedTarget(def) ?: return Prepared.Refused(LaunchResult.NotInstalled(def))

        fun spec(uri: String) = IntentSpecBuilder.build(
            def, target, pick,
            RomVars(
                uri = uri,
                path = SafPaths.documentIdToPath(game.authority, game.documentId),
                name = game.title,
                contents = { readFirstLine(Uri.parse(game.uri)) },
            ),
        )
        fun kindOf(spec: IntentSpec) = openGames?.let { plan(spec.signature(), it.record(spec.packageName), it.bootCount(), it.updateTime(spec.packageName), startOver) }
            ?: if (startOver) StartKind.StartOver else StartKind.New

        // Picking the ROM folder again changes the game's URI. Going back into it sends the one it was started with.
        val earlier = open?.uri?.takeIf { !startOver && it.isNotEmpty() && it != game.uri }
        val kept = earlier?.let { (spec(it) as? BuildResult.Ok)?.spec }?.takeIf { kindOf(it) == StartKind.Continue }
        val built = kept ?: when (val r = spec(game.uri)) {
            is BuildResult.Ok -> r.spec
            is BuildResult.MissingValue ->
                return Prepared.Refused(
                    if (r.variable == "rom.path") LaunchResult.NeedsFilePath(def)
                    else LaunchResult.Failed(def, "Missing value for {${r.variable}}"),
                )
            is BuildResult.BadTemplate -> return Prepared.Refused(LaunchResult.Failed(def, r.message))
        }
        fun ready(spec: IntentSpec, kind: StartKind, uri: String, anew: Ready? = null) =
            Ready(def, target.`package`, spec, kind, game.stableKey, pick.vars, uri, anew)
        if (kept == null) return Prepared.Go(ready(built, kindOf(built), game.uri))
        val anew = (spec(game.uri) as? BuildResult.Ok)?.let { ready(it.spec, StartKind.New, game.uri) }
        return Prepared.Go(ready(kept, StartKind.Continue, checkNotNull(earlier), anew))
    }

    /** The open record for [game] that [choice] (null: the latest) would go back into. */
    private fun openRecord(game: Game, choice: EmulatorChoice?): OpenRecord? =
        openGames?.openFor(game.stableKey)?.firstOrNull {
            if (choice == null) registry.emulator(it.emulator) != null else it.emulator == choice.emulator && it.vars == choice.vars
        }

    /** True when starting [game] goes back into it rather than starting it: no launch animation then. */
    fun continues(game: Game, choice: EmulatorChoice? = null): Boolean {
        val record = openRecord(game, choice) ?: return false
        // Asked on the main thread: a template that reads the ROM file is taken at the record's word.
        if (registry.emulator(record.emulator)?.launch?.template()?.contains("{rom.contents}") == true) return true
        return (prepare(game, choice) as? Prepared.Go)?.ready?.kind == StartKind.Continue
    }

    /**
     * Starts a prepared launch on [displayId]. With [animated] the emulator's window opens with no
     * transition of its own (a zero-length one), so it appears under the launch animation's black.
     * A Continue that Android refuses is tried once more as a new start.
     */
    fun start(ready: Ready, displayId: Int = 0, animated: Boolean = false): LaunchResult {
        val options = if (animated) ActivityOptions.makeCustomAnimation(context, 0, 0) else ActivityOptions.makeBasic()
        options.setLaunchDisplayId(displayId)
        if (ready.kind == StartKind.Continue) {
            var result = continueIntent(ready)?.let { fire(ready, it, options) }
            // The permission for an earlier folder's URI may be gone: the running game needs none.
            if (result !is LaunchResult.Launched && ready.anew != null) result = continueIntent(ready)?.let { fire(ready, it.withoutGrants(), options) }
            // Tried once more as a new start, but never closing the emulator that holds this game.
            val anew = ready.anew ?: ready
            return result as? LaunchResult.Launched ?: fire(anew, anew.spec.toIntent(StartKind.New), options)
        }
        val intent = ready.spec.toIntent(ready.kind)
        if (mayClose(ready, intent)) {
            close(ready.packageName)
            openGames?.forget(ready.packageName) // whatever was open there is gone, whether or not the start works
        }
        return fire(ready, intent, options)
    }

    /**
     * Whether [ready] closes its emulator first: a Start over of an open game, or, where the emulator needs it to
     * switch, a new start of anything but the game Wii-S has open there (it may hold one Wii-S never saw). Only
     * when Android will accept the start: a launch it refuses must leave the emulator alone.
     */
    private fun mayClose(ready: Ready, intent: Intent): Boolean {
        val there = openGames?.record(ready.packageName)
        if (ready.kind == StartKind.StartOver) {
            if (there == null) return false
        } else if (!ready.emulator.closeToSwitch || there?.gameKey == ready.gameKey) {
            return false
        }
        val activity = intent.component?.let { runCatching { pm.getActivityInfo(it, 0) }.getOrNull() } ?: return false
        return activity.exported && activity.permission.let { it == null || context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    }

    private fun Intent.withoutGrants() = apply {
        clipData = null
        flags = flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION).inv()
    }

    /** The intent that goes back into the open game; null when a "front" emulator has no launcher activity. */
    private fun continueIntent(ready: Ready): Intent? {
        val intent = if (ready.emulator.resume == "front") {
            pm.getLaunchIntentForPackage(ready.packageName)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        } else {
            ready.spec.toIntent(StartKind.Continue)
        }
        // Not for "front" (the launcher intent already brings it up), nor where the launch screen finishes itself.
        val reorder = ready.emulator.resume != "front" && !ready.emulator.launcherFinishes
        if (reorder && openGames?.record(ready.packageName)?.openedAsApp == true) intent?.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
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
                        uri = ready.uri,
                        launch = def.launch.template(),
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
