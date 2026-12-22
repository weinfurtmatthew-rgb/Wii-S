package app.wiis.launcher.launch

import android.graphics.Bitmap
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import app.wiis.designsystem.launch.GlbMesh
import app.wiis.designsystem.launch.LaunchFamily
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * The launch sequence's OpenGL ES 3.0 drawing for one window. Thin on purpose: [LaunchFrame] works out what to draw (the same
 * order and numbers as the workbench's WebGL2 preview, with the same GLSL), and this only compiles the shared shaders, uploads the shared
 * meshes and two pictures, and sets uniforms. Nothing is allocated per frame. Any exception marks the renderer unavailable for the
 * process (launching then takes the Off path); none reaches the user.
 */
class LaunchRenderer(
    private val side: LaunchSide,
    private val assets: LaunchAssets,
    private val sequence: LaunchSequence,
    private val now: () -> Double,
    private val report: (LaunchRendererStatus) -> Unit,
) : GLSurfaceView.Renderer {

    private class Prog(val id: Int, val uniforms: HashMap<String, Int>) {
        fun loc(name: String): Int = uniforms[name] ?: -1
    }

    private class GlMesh(val vao: Int, val vbo: Int, val ibo: Int, val count: Int)

    private var lit: Prog? = null
    private var card: Prog? = null
    private var fx: Prog? = null
    private val familyMeshes = HashMap<LaunchFamily, GlMesh>()
    private val slotMeshes = HashMap<String, GlMesh>()
    /** Each slot plate's triangles, for telling which part of the card the plate can cover. */
    private val slotShapes = HashMap<String, SlotShape>()
    private var quad: GlMesh? = null
    private var fxVao = 0
    private var fxVbo = 0
    private var emptyTex = 0
    private var cardTex = 0
    private var labelTex = 0
    private var uploadedRun = -1L
    private var uploadedCard: Bitmap? = null
    private var uploadedArt: Bitmap? = null
    private var glVersion = ""
    private var failed = false
    private var width = 0
    private var height = 0
    private var okReported = false
    /** Clears the window to nothing. A seam so a test can see that every end of a run clears (the GL calls need a device). */
    internal var clearer: (Int, Int) -> Unit = { w, h ->
        GLES30.glViewport(0, 0, w, h)
        GLES30.glClearColor(0f, 0f, 0f, 0f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
    }
    /** For a test: the window's size without a surface. */
    internal fun sizeForTest(w: Int, h: Int) { width = w; height = h }
    private var checkedRun = -1L

    private val plan = FramePlan()
    /** The palettes of the run being drawn, parsed once when it changes (not every frame). [pal] is the one in use. */
    private val cartPal = FloatArray(LaunchPalette.FLOATS)
    private val slotPal = FloatArray(LaunchPalette.FLOATS)
    private var pal = cartPal
    private val glow = FloatArray(3)
    private val ambient = FloatArray(3)
    private var ambientFor: LaunchRun? = null

    /** The 3D view is not big enough to be the whole window (it is parked): nothing is drawn and no frame is reported. */
    private val parked: Boolean get() = width < MIN_SIZE || height < MIN_SIZE

    /** The context has been made and the programs built (or the attempt failed): the first run will not wait for the shaders. */
    @Volatile var warm = false
        private set

    /** The window stopped and its context will go. */
    fun cold() { warm = false }

    override fun onSurfaceCreated(unused: GL10?, config: EGLConfig?) {
        warm = false
        // A new context knows nothing of the old one: every program, buffer and texture is made again.
        lit = null; card = null; fx = null
        familyMeshes.clear(); slotMeshes.clear(); quad = null
        uploadedRun = -1L; uploadedCard = null; uploadedArt = null; ambientFor = null
        cardTex = 0; labelTex = 0; emptyTex = 0; standInTex = 0
        try {
            glVersion = GLES30.glGetString(GLES30.GL_VERSION).orEmpty()
            LaunchGlReport.renderer = GLES30.glGetString(GLES30.GL_RENDERER).orEmpty().take(80)
            LaunchGlReport.version = glVersion.take(80)
            LaunchGlReport.config = describe(config)
            require(glVersion.startsWith("OpenGL ES 3")) { "OpenGL ES 3 is not available ($glVersion)" }
            build()
            if (!okReported) { okReported = true; report(LaunchRendererStatus.Ok(glVersion.removePrefix("OpenGL ES ").take(24), null)) }
            // A new surface holds whatever the last one showed, until something is drawn: the first frame clears it.
            clearer(width, height)
        } catch (t: Throwable) {
            fail(t)
        }
        warm = true
    }

    /** The chosen EGL config as "r8 g8 b8 a8 depth16 samples4" (numbers only). */
    private fun describe(config: EGLConfig?): String = try {
        val egl = javax.microedition.khronos.egl.EGLContext.getEGL() as javax.microedition.khronos.egl.EGL10
        val d = egl.eglGetCurrentDisplay()
        val v = IntArray(1)
        fun a(id: Int, n: String) = n + (if (config != null && egl.eglGetConfigAttrib(d, config, id, v)) v[0] else -1)
        listOf(a(0x3024, "r"), a(0x3023, "g"), a(0x3022, "b"), a(0x3021, "a"), a(0x3025, "depth"), a(0x3031, "samples")).joinToString(" ")
    } catch (t: Throwable) { "unknown" }

    override fun onSurfaceChanged(unused: GL10?, w: Int, h: Int) {
        width = w; height = h
        LaunchGlReport.fact(side, "surface", "${w}x$h px, viewport 0,0,${w}x$h")
        if (!failed) GLES30.glViewport(0, 0, w, h)
    }

    override fun onDrawFrame(unused: GL10?) {
        if (failed) return
        try {
            val run = sequence.current
            if (run != null && run.id == softEnded) { clear(); return }
            if (run == null) {
                if (uploadedRun != -1L) { freeTextures(); LaunchGlReport.fact(side, "stop", "the run ended (the overlay was cleared)") }
                // Every frame with no run clears the window, whatever the last frame was: a buffer that is swapped in without being cleared
                // can show the dim of an earlier run (after the emulator, after a lost surface). Frames with no run are rare (the view is parked).
                clear()
                return
            }
            if (parked) { clear(); return }
            if (run.id != uploadedRun || run.card !== uploadedCard || run.art !== uploadedArt) uploadTextures(run)
            // Nothing is drawn until the pictures are in, so the card never changes under the tile.
            if (run.phase == LaunchPhase.Preroll && !run.picturesReady) { clear(); return }
            val t = now()
            LaunchFrame.plan(run, side, t, assets, plan)
            if (run.id != checkedRun) {
                checkedRun = run.id; resetQueries(); errorFrames = 0; cartNotes = 0; frameNo = 0
                LaunchGlReport.newRun(side)
                val win = if (side == LaunchSide.Top) app.wiis.designsystem.launch.LaunchWindow.Top else app.wiis.designsystem.launch.LaunchWindow.Bottom
                val r = run.params.layout.rect(win)
                LaunchGlReport.fact(side, "rect", "${r.x0.toInt()},${r.y0.toInt()} to ${r.x1.toInt()},${r.y1.toInt()} dp")
            }
            frameNo++
            LaunchGlReport.drawing(side, run.phase, plan.t.toInt())
            draw(run)
            LaunchGlReport.frame(side, run.id)
            if (run.phase == LaunchPhase.Preroll) {
                if (sequence.frameDrawn(side, run.id, t) && side == LaunchSide.Top) {
                    report(LaunchRendererStatus.Ok(glVersion.removePrefix("OpenGL ES ").take(24), (t - run.startedAtMs).toLong().coerceAtLeast(0)))
                }
            }
        } catch (t: Throwable) {
            fail(t)
        }
    }

    // ---- building ---------------------------------------------------------------------------------

    private fun build() {
        val s = assets.shaders
        makeQueries()
        lit = program("lit", s.getValue("lit.vert"), s.getValue("lit.frag"))
        card = program("card", s.getValue("lit.vert"), s.getValue("card.frag"))
        fx = program("fx", s.getValue("fx.vert"), s.getValue("fx.frag"))
        familyMeshes.clear(); slotMeshes.clear()
        for ((family, mesh) in assets.meshes) familyMeshes[family] = upload(mesh)
        for ((name, mesh) in assets.slots) { slotMeshes[name] = upload(mesh); slotShapes[name] = SlotShape(mesh) }
        quad = quadMesh()
        buildFx()
        emptyTex = texture(null)
        uploadedRun = -1L; uploadedCard = null; uploadedArt = null
    }

    private fun program(name: String, vs: String, fs: String): Prog {
        val v = shader("$name.vert", GLES30.GL_VERTEX_SHADER, vs)
        val f = shader("$name.frag", GLES30.GL_FRAGMENT_SHADER, fs)
        val p = GLES30.glCreateProgram()
        GLES30.glAttachShader(p, v); GLES30.glAttachShader(p, f)
        arrayOf("aPos", "aNormal", "aUV", "aMat").forEachIndexed { i, n -> GLES30.glBindAttribLocation(p, i, n) }
        GLES30.glLinkProgram(p)
        val ok = IntArray(1)
        GLES30.glGetProgramiv(p, GLES30.GL_LINK_STATUS, ok, 0)
        LaunchGlReport.shader("$name link", if (ok[0] == 0) "FAILED " + GLES30.glGetProgramInfoLog(p).take(80) else "ok")
        if (ok[0] == 0) throw IllegalStateException("Program link: " + GLES30.glGetProgramInfoLog(p).take(80))
        GLES30.glDeleteShader(v); GLES30.glDeleteShader(f)
        val count = IntArray(1)
        GLES30.glGetProgramiv(p, GLES30.GL_ACTIVE_UNIFORMS, count, 0)
        val map = HashMap<String, Int>()
        val size = IntArray(1); val type = IntArray(1)
        for (i in 0 until count[0]) {
            val name = GLES30.glGetActiveUniform(p, i, size, 0, type, 0)
            map[name.removeSuffix("[0]")] = GLES30.glGetUniformLocation(p, name)
        }
        return Prog(p, map)
    }

    private fun shader(name: String, type: Int, src: String): Int {
        val s = GLES30.glCreateShader(type)
        GLES30.glShaderSource(s, src)
        GLES30.glCompileShader(s)
        val ok = IntArray(1)
        GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, ok, 0)
        LaunchGlReport.shader(name, if (ok[0] == 0) "FAILED " + GLES30.glGetShaderInfoLog(s).take(80) else "ok")
        if (ok[0] == 0) throw IllegalStateException("Shader compile: " + GLES30.glGetShaderInfoLog(s).take(80))
        return s
    }

    private fun upload(mesh: GlbMesh): GlMesh {
        val (data, index) = mesh.interleaved()
        return glMesh(data, index)
    }

    private fun glMesh(data: FloatArray, index: IntArray): GlMesh {
        val ids = IntArray(3)
        GLES30.glGenVertexArrays(1, ids, 0)
        GLES30.glGenBuffers(2, ids, 1)
        GLES30.glBindVertexArray(ids[0])
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, ids[1])
        val fb: FloatBuffer = ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().put(data).apply { position(0) }
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, data.size * 4, fb, GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ids[2])
        val ib: IntBuffer = ByteBuffer.allocateDirect(index.size * 4).order(ByteOrder.nativeOrder()).asIntBuffer().put(index).apply { position(0) }
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, index.size * 4, ib, GLES30.GL_STATIC_DRAW)
        val stride = GlbMesh.FLOATS_PER_VERTEX * 4
        intArrayOf(3, 3, 2, 1).forEachIndexed { i, n ->
            GLES30.glEnableVertexAttribArray(i)
            GLES30.glVertexAttribPointer(i, n, GLES30.GL_FLOAT, false, stride, intArrayOf(0, 12, 24, 32)[i])
        }
        GLES30.glBindVertexArray(0)
        return GlMesh(ids[0], ids[1], ids[2], index.size)
    }

    private fun quadMesh(): GlMesh = glMesh(
        floatArrayOf(
            -0.5f, -0.5f, 0f, 0f, 0f, 1f, 0f, 0f, 0f,
            0.5f, -0.5f, 0f, 0f, 0f, 1f, 1f, 0f, 0f,
            0.5f, 0.5f, 0f, 0f, 0f, 1f, 1f, 1f, 0f,
            -0.5f, 0.5f, 0f, 0f, 0f, 1f, 0f, 1f, 0f,
        ),
        intArrayOf(0, 1, 2, 0, 2, 3),
    )

    private fun buildFx() {
        val ids = IntArray(2)
        GLES30.glGenVertexArrays(1, ids, 0)
        GLES30.glGenBuffers(1, ids, 1)
        fxVao = ids[0]; fxVbo = ids[1]
        GLES30.glBindVertexArray(fxVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, fxVbo)
        val v = floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 0f, 1f, 1f, 0f, 1f)
        val fb = ByteBuffer.allocateDirect(v.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().put(v).apply { position(0) }
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, v.size * 4, fb, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 8, 0)
        GLES30.glBindVertexArray(0)
    }

    private fun texture(bitmap: Bitmap?): Int {
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ids[0])
        if (bitmap != null) {
            GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bitmap, 0)
            GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
        } else {
            val grey = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder()).put(byteArrayOf(128.toByte(), 128.toByte(), 128.toByte(), 255.toByte())).apply { position(0) }
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA, 1, 1, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, grey)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        }
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        return ids[0]
    }

    private fun deleteTexture(id: Int) { if (id != 0 && id != emptyTex) GLES30.glDeleteTextures(1, intArrayOf(id), 0) }

    /** This run's pictures: the card (the top window only draws it) and the label. A picture that cannot be uploaded is left out: a plain console-colour card or label is drawn. */
    private fun uploadTextures(run: LaunchRun) {
        freeTextures()
        uploadedRun = run.id; uploadedCard = run.card; uploadedArt = run.art
        if (side == LaunchSide.Top) cardTex = upload(run.card)
        labelTex = upload(run.labelBitmap())
    }

    private fun upload(bitmap: Bitmap?): Int {
        if (bitmap == null || bitmap.isRecycled) return 0
        return try {
            texture(bitmap)
        } catch (e: Exception) {
            0
        } catch (e: OutOfMemoryError) {
            0
        }
    }

    /** Frees the pictures, within a frame of the overlay going. */
    private fun freeTextures() {
        deleteTexture(cardTex); deleteTexture(labelTex)
        cardTex = 0; labelTex = 0
        uploadedRun = -1L; uploadedCard = null; uploadedArt = null
        ambientFor = null
    }

    private fun clear() = clearer(width, height)

    /** The run a draw check gave up on (its launch goes plain; the renderer stays). */
    private var softEnded = -1L

    private fun fail(t: Throwable) {
        if (failed) return
        if (t is DrawVerdict) {
            // One count for the launch, shared by both windows (a run with a verdict on either counts once). The first verdict: this launch goes the plain way and the
            // renderer is kept (a wrong verdict must not switch the animation off for good); the second launch in a row with one switches it off.
            val inARow = sequence.verdictOn(checkedRun)
            if (inARow < 2) {
                softEnded = checkedRun
                LaunchGlReport.error(t)
                try { clear() } catch (ignored: Throwable) { }
                report(LaunchRendererStatus.Rejected((t.message ?: "nothing drawn").take(80), inARow))
                return
            }
        }
        failed = true
        LaunchGlReport.error(t)
        // What this window showed last (the dim and the shadows of a frame cut short) must not stay on the screen.
        try { clear() } catch (ignored: Throwable) { }
        // The reason is the error's class and a short text; never a path or a game's name.
        val why = (t.javaClass.simpleName + (t.message?.let { ": " + it.take(80) } ?: "")).take(120)
        report(LaunchRendererStatus.Unavailable(why))
    }

    // ---- drawing ----------------------------------------------------------------------------------

    private fun draw(run: LaunchRun) {
        val p = run.params
        val k = p.tokens
        GLES30.glViewport(0, 0, width, height)
        GLES30.glClearColor(0f, 0f, 0f, 0f)
        GLES30.glClearDepthf(1f)
        GLES30.glDepthMask(true)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        // The depth test is left on by the last frame's cartridge: the full-window effects (the dim, the shadows) are drawn at depth 0, in front of every
        // mesh, so with the test on they would write that depth and every card and cartridge after them would be rejected. Every frame starts with it off.
        depthState.reset()
        pollQueries()
        if (ambientFor !== run) {
            LaunchPalette.rgb(k.ambientTint, ambient, 0)
            val mx = maxOf(ambient[0], ambient[1], ambient[2]).let { if (it <= 0f) 1f else it }
            ambient[0] /= mx; ambient[1] /= mx; ambient[2] /= mx
            LaunchPalette.cart(k, run.systemColor, cartPal)
            LaunchPalette.slot(k, run.systemColor, slotPal)
            LaunchPalette.glow(k, run.systemColor, glow)
            ambientFor = run
        }
        cardInFrame = false; cardBoxValid = false; slotInFrame = false; slotShape = null
        for (i in 0 until plan.count) { val kd = plan.calls[i].kind; if (kd == DrawKind.Card) cardInFrame = true; if (kd == DrawKind.Slot) slotInFrame = true }
        for (i in 0 until plan.count) {
            val c = plan.calls[i]
            val needDepth = c.kind == DrawKind.Slot || c.kind == DrawKind.Card || c.kind == DrawKind.Cart
            depthState.want(needDepth)
            when (c.kind) {
                DrawKind.Dim -> {
                    fxPass(0); GLES30.glUniform1f(fx!!.loc("uDim"), c.v[0])
                    // The dim covers the whole window, so it always has samples: the control for the card's and cartridge's queries.
                    val q = beginQuery(Q_DIM, true)
                    try { fxDraw() } finally { endQuery(q) }
                }
                DrawKind.Shadow -> {
                    fxPass(1)
                    val f = fx!!
                    GLES30.glUniform4f(f.loc("uSh"), c.v[0], c.v[1], c.v[2], c.v[3])
                    GLES30.glUniform3f(f.loc("uShP"), c.v[4], c.v[5], c.v[6])
                    fxDraw()
                }
                DrawKind.Slot -> {
                    pal = slotPal
                    // Where the plate lands on the screen: the card behind it (the plate writes depth) is not judged there.
                    slotShape = slotShapes[c.mesh.slot]?.takeIf { projectSlot(c.model, it) }
                    litDraw(run, c, slotMeshes.getValue(c.mesh.slot), false)
                }
                DrawKind.Cart -> {
                    pal = cartPal
                    // Not judged while the cartridge could be behind the card (the card writes depth, so it has no samples on a correct driver): when the card is in the
                    // frame only once the cartridge's bounds on the screen are clear of the card's. Nor inside the slot (its clip line hides it on purpose): only while
                    // some part of it is surely above the line.
                    val q = beginQuery(Q_CART, aboveClip(c) && centre(c) && exposed(c))
                    try { litDraw(run, c, familyMeshes.getValue(c.mesh), true) } finally { endQuery(q) }
                    // Where the cartridge lands in this window at a few moments of the run (for the Report).
                    if (side == LaunchSide.Top && c.alpha > 0.5f && cartNotes < 4 && frameNo % 20 == 0 && centre(c)) {
                        cartNotes++
                        LaunchGlReport.note(side, "cartridge middle at $spotX,$spotY of ${width}x$height, t ${plan.t.toInt()} ms")
                    }
                }
                DrawKind.Card -> {
                    cardBoxValid = project(c.model, 0.5f, 0.5f, 0f, cardBox)
                    val q = beginQuery(Q_CARD, cardBoxValid && centre(c) && clearOfSlot(c.model))
                    try { cardDraw(run, c) } finally { endQuery(q) }
                }
                DrawKind.Glow -> {
                    fxPass(2)
                    val f = fx!!
                    GLES30.glUniform3f(f.loc("uGlowCol"), glow[0], glow[1], glow[2])
                    GLES30.glUniform4f(f.loc("uGlow"), c.v[0], c.v[1], c.v[2], c.v[3])
                    GLES30.glUniform2f(f.loc("uGlowP"), k.glowSoft, c.v[4])
                    GLES30.glUniform3f(f.loc("uGlowShape"), k.glowFalloff, k.glowFront, k.glowFrontW)
                    fxDraw()
                }
            }
            // A driver error from the lit or card passes ends the renderer (the run goes the plain way); one from the effects is only noted.
            if (errorFrames < ERROR_FRAMES) {
                val e = GLES30.glGetError()
                if (e != GLES30.GL_NO_ERROR) {
                    LaunchGlReport.lastError = "GL error 0x" + Integer.toHexString(e) + " after " + c.kind
                    if (c.kind == DrawKind.Slot || c.kind == DrawKind.Card || c.kind == DrawKind.Cart) throw IllegalStateException("GL error 0x" + Integer.toHexString(e) + " in " + c.kind)
                }
            }
        }
        depthState.reset()
        GLES30.glBindVertexArray(0)
        if (errorFrames < ERROR_FRAMES) errorFrames++
    }

    private val depthState = DepthState { on ->
        if (on) { GLES30.glEnable(GLES30.GL_DEPTH_TEST); GLES30.glDepthFunc(GLES30.GL_LEQUAL) } else GLES30.glDisable(GLES30.GL_DEPTH_TEST)
    }
    private var errorFrames = 0
    private var cartNotes = 0
    private var frameNo = 0
    private var spotX = 0
    private var spotY = 0

    private var cardBoxValid = false
    private var cardInFrame = false
    private var slotInFrame = false
    /** The slot plate in this frame, its points projected; null when there is none or it could not be projected. */
    private var slotShape: SlotShape? = null

    /**
     * True when part of the cartridge [c] is certainly above the slot's clip line (world y grows downward; what is below the line is discarded): the largest
     * ball inside its box, centred on it, reaches above the line by [CLIP_MARGIN] dp. The box is closed, so some of its surface is above the line too, and a
     * query counts any sample, so a half-hidden cartridge still passes on a healthy driver.
     */
    private fun aboveClip(c: DrawCall): Boolean {
        if (c.clipY >= DrawCall.NO_CLIP) return true
        val sz = assets.size(c.mesh)
        val m = c.model
        fun half(col: Int, size: Float) = 0.5f * size * kotlin.math.sqrt(m[col] * m[col] + m[col + 1] * m[col + 1] + m[col + 2] * m[col + 2])
        val r = minOf(half(0, sz[0]), half(4, sz[1]), half(8, sz[2]))
        return m[13] + (-r) <= c.clipY - CLIP_MARGIN
    }

    /** True when no card is in this frame, or the cartridge [c]'s bounds on the screen do not touch the card's (so the card cannot cover any of it). */
    private fun exposed(c: DrawCall): Boolean {
        if (!cardInFrame) return true
        if (!cardBoxValid) return false
        val sz = assets.size(c.mesh)
        val m = c.model
        if (!project(m, 0.5f * sz[0], 0.5f * sz[1], 0.5f * sz[2], cartBox)) return false
        val g = 0.02f
        return cartBox[0] > cardBox[2] + g || cartBox[2] < cardBox[0] - g || cartBox[1] > cardBox[3] + g || cartBox[3] < cardBox[1] - g
    }

    /**
     * True when no slot plate is in this frame, or some spot of the card (under [model]) lies outside the plate's outline on the screen. The plate writes
     * depth, so a card wholly behind it has no samples on a correct driver; a spot outside the outline is not covered, and a query counts any sample. The
     * outline is the plate's own triangles: its box would also take in the open space between its raised parts, where the card shows.
     */
    private fun clearOfSlot(model: FloatArray): Boolean {
        if (!slotInFrame) return true
        val shape = slotShape ?: return false
        for (iy in 0 until CARD_SPOTS) for (ix in 0 until CARD_SPOTS) {
            // Kept off the card's edge, whose corners are rounded.
            val lx = -0.4f + 0.8f * ix / (CARD_SPOTS - 1); val ly = -0.4f + 0.8f * iy / (CARD_SPOTS - 1)
            if (!projectPoint(model, lx, ly, 0f, corner)) return false
            val x = corner[0]; val y = corner[1]
            if (kotlin.math.abs(x) > 0.98f || kotlin.math.abs(y) > 0.98f) continue
            val g = 0.01f
            if (!shape.covers(x, y) && !shape.covers(x - g, y) && !shape.covers(x + g, y) && !shape.covers(x, y - g) && !shape.covers(x, y + g)) return true
        }
        return false
    }

    /** Projects the plate's points under [model]; false when any is behind the eye. */
    private fun projectSlot(model: FloatArray, shape: SlotShape): Boolean {
        val p = shape.points
        for (i in 0 until p.size / 3) {
            if (!projectPoint(model, p[i * 3], p[i * 3 + 1], p[i * 3 + 2], corner)) return false
            shape.flat[i * 2] = corner[0]; shape.flat[i * 2 + 1] = corner[1]
        }
        return true
    }

    /** A slot plate's points and triangles; [flat] is where the points land on the screen this frame (normalised x, y). */
    private class SlotShape(mesh: app.wiis.designsystem.launch.GlbMesh) {
        val points: FloatArray
        val flat: FloatArray
        private val index: IntArray

        init {
            val ps = ArrayList<Float>(); val ix = ArrayList<Int>()
            for (p in mesh.primitives) { val base = ps.size / 3; for (v in p.positions) ps += v; for (i in p.indices) ix += base + i }
            points = ps.toFloatArray(); index = ix.toIntArray(); flat = FloatArray(points.size / 3 * 2)
        }

        /** True when any triangle, whichever way it faces, contains the screen point. */
        fun covers(x: Float, y: Float): Boolean {
            var i = 0
            while (i + 2 < index.size) {
                val a = index[i] * 2; val b = index[i + 1] * 2; val c = index[i + 2] * 2
                val d0 = side(a, b, x, y); val d1 = side(b, c, x, y); val d2 = side(c, a, x, y)
                if ((d0 >= 0f && d1 >= 0f && d2 >= 0f) || (d0 <= 0f && d1 <= 0f && d2 <= 0f)) return true
                i += 3
            }
            return false
        }

        private fun side(a: Int, b: Int, x: Float, y: Float) = (flat[b] - flat[a]) * (y - flat[a + 1]) - (flat[b + 1] - flat[a + 1]) * (x - flat[a])
    }

    /** Where the middle of [c] lands in the window (pixels, from the bottom left) into [spotX], [spotY]; false when it is off the screen or too near an edge to judge. */
    private fun centre(c: DrawCall): Boolean {
        val m = c.model; val v = plan.viewProjection
        val x = m[12]; val y = m[13]; val z = m[14]
        val w = v[3] * x + v[7] * y + v[11] * z + v[15]
        if (w <= 0f) return false
        val nx = (v[0] * x + v[4] * y + v[8] * z + v[12]) / w
        val ny = (v[1] * x + v[5] * y + v[9] * z + v[13]) / w
        if (kotlin.math.abs(nx) > 0.9f || kotlin.math.abs(ny) > 0.9f) return false
        spotX = ((nx + 1f) / 2f * width).toInt().coerceIn(0, width - 1)
        spotY = ((ny + 1f) / 2f * height).toInt().coerceIn(0, height - 1)
        return true
    }

    // ---- is the card (and the cartridge) really drawn? ------------------------------------------------

    /**
     * An occlusion query (any samples passed, OpenGL ES 3.0 core) around the card's and the cartridge's draw calls, and one around the dim, which covers the
     * whole window and so always has samples: the control. A driver that rejects the card (the Thor's depth bug) gives the dim samples and the card none. This
     * does not depend on what the picture holds (a see-through middle still has samples), on the card's opacity or on how long the card is up (Short mode).
     * Answers are read later, never waited for; up to [BATCHES] batches are in flight, so a driver that answers a few frames late loses no judged frame.
     * [WATCH_FRAMES] judged draws in a row with no samples, counted across launches until one passes, are a verdict: [DrawVerdict] (see [fail]).
     */
    private class Batch { val ids = IntArray(3); val pending = BooleanArray(3); val gapBefore = BooleanArray(3); var open = false }
    private val batches = Array(BATCHES) { Batch() }
    private var current: Batch? = null
    private val verdictSeen = BooleanArray(3)
    private val missedQ = IntArray(3)
    private val answer = IntArray(1)
    /** Each query's answer in the batch being read: 1 passed, 0 not, -1 not asked. */
    private val passed = IntArray(3)
    private var queriesMade = false

    private fun makeQueries() {
        val all = IntArray(BATCHES * 3)
        GLES30.glGenQueries(all.size, all, 0)
        for ((i, b) in batches.withIndex()) { for (k in 0 until 3) b.ids[k] = all[i * 3 + k]; b.pending.fill(false); b.open = false }
        queriesMade = all[0] != 0
        current = null
    }

    /** A new run begins: the previous one is accounted for (the miss counts are kept: they carry over until a draw passes). */
    private fun resetQueries() {
        for (b in batches) { b.pending.fill(false); b.open = false }
        verdictSeen.fill(false)
        // The frames between runs are not a gap in judging (the miss counts are kept across launches on purpose).
        judgedNow.fill(true); gap.fill(false)
    }

    /** Starts the query [kind] when this frame has a batch and [judged]; the kind or -1. */
    private fun beginQuery(kind: Int, judged: Boolean): Int {
        if (judged) judgedNow[kind] = true
        val b = current ?: return -1
        if (!judged) return -1
        b.gapBefore[kind] = gap[kind]; gap[kind] = false
        GLES30.glBeginQuery(GLES30.GL_ANY_SAMPLES_PASSED, b.ids[kind])
        b.pending[kind] = true
        return kind
    }

    private fun endQuery(q: Int) { if (q >= 0) { GLES30.glEndQuery(GLES30.GL_ANY_SAMPLES_PASSED); current?.open = true } }

    /** [gap]: a frame passed without this kind being judged since the last one issued: the misses before it are not joined to those after it. */
    private val gap = BooleanArray(3)
    private val judgedNow = BooleanArray(3)

    /** Reads the batches that have answered (oldest first), then takes a free one for this frame. */
    private fun pollQueries() {
        for (k in 0 until 3) { if (!judgedNow[k]) gap[k] = true; judgedNow[k] = false }
        if (!queriesMade) { current = null; return }
        for (b in batches) if (b.open) {
            var ready = true
            for (k in 0 until 3) if (b.pending[k]) {
                GLES30.glGetQueryObjectuiv(b.ids[k], GLES30.GL_QUERY_RESULT_AVAILABLE, answer, 0)
                if (answer[0] == 0) { ready = false; break }
            }
            if (ready) evaluate(b)
        }
        current = batches.firstOrNull { !it.open }
    }

    private fun evaluate(b: Batch) {
        b.open = false
        passed.fill(-1)
        for (k in 0 until 3) if (b.pending[k]) {
            GLES30.glGetQueryObjectuiv(b.ids[k], GLES30.GL_QUERY_RESULT, answer, 0)
            passed[k] = if (answer[0] != 0) 1 else 0
            b.pending[k] = false
        }
        if (passed[Q_DIM] == 0) { LaunchGlReport.drawCheck = "unusable (the dim's own query read as nothing)"; return }
        if (passed[Q_DIM] < 0) return
        for (k in Q_CARD..Q_CART) {
            if (passed[k] < 0) continue
            if (b.gapBefore[k]) missedQ[k] = 0
            LaunchGlReport.drawCheck = "ok"
            val what = if (k == Q_CARD) "card" else "cartridge"
            if (passed[k] == 1) {
                missedQ[k] = 0; sequence.passedOn(checkedRun)
                if (!verdictSeen[k]) { verdictSeen[k] = true; LaunchGlReport.note(side, "$what query: drawn") }
            } else {
                if (missedQ[k] == 0) LaunchGlReport.note(side, "$what query: NOT drawn")
                missedQ[k]++
                if (missedQ[k] >= WATCH_FRAMES) { missedQ[k] = 0; throw DrawVerdict(if (k == Q_CARD) "Card not on the screen" else "Cartridge not on the screen") }
            }
        }
    }

    // The card's and the cartridge's bounds on the screen (normalised, min x, min y, max x, max y), to tell when the cartridge cannot be behind the card.
    private val cardBox = FloatArray(4)
    private val cartBox = FloatArray(4)
    private val corner = FloatArray(3)

    /** Projects the box of half sizes [hx], [hy], [hz] under [model] into [out]; false when any corner is behind the eye. */
    private fun project(model: FloatArray, hx: Float, hy: Float, hz: Float, out: FloatArray): Boolean {
        out[0] = Float.MAX_VALUE; out[1] = Float.MAX_VALUE; out[2] = -Float.MAX_VALUE; out[3] = -Float.MAX_VALUE
        for (i in 0 until 8) {
            if (!projectPoint(model, if (i and 1 == 0) -hx else hx, if (i and 2 == 0) -hy else hy, if (i and 4 == 0) -hz else hz, corner)) return false
            val nx = corner[0]; val ny = corner[1]
            if (nx < out[0]) out[0] = nx; if (ny < out[1]) out[1] = ny
            if (nx > out[2]) out[2] = nx; if (ny > out[3]) out[3] = ny
        }
        return true
    }

    /** Where the point [lx], [ly], [lz] under [model] lands on the screen (normalised) into [out]; false when it is behind the eye. */
    private fun projectPoint(model: FloatArray, lx: Float, ly: Float, lz: Float, out: FloatArray): Boolean {
        val v = plan.viewProjection
        val x = model[0] * lx + model[4] * ly + model[8] * lz + model[12]
        val y = model[1] * lx + model[5] * ly + model[9] * lz + model[13]
        val z = model[2] * lx + model[6] * ly + model[10] * lz + model[14]
        val w = v[3] * x + v[7] * y + v[11] * z + v[15]
        if (w <= 0f) return false
        out[0] = (v[0] * x + v[4] * y + v[8] * z + v[12]) / w
        out[1] = (v[1] * x + v[5] * y + v[9] * z + v[13]) / w
        return true
    }

    private fun fxPass(pass: Int) {
        val f = fx!!
        GLES30.glUseProgram(f.id)
        GLES30.glUniform4f(f.loc("uRect"), plan.rect[0], plan.rect[1], plan.rect[2], plan.rect[3])
        GLES30.glUniform1i(f.loc("uPass"), pass)
        GLES30.glBindVertexArray(fxVao)
    }

    private fun fxDraw() = GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 6)

    private fun common(prog: Prog, run: LaunchRun, c: DrawCall) {
        val k = run.params.tokens
        val l = run.params.layout
        GLES30.glUseProgram(prog.id)
        GLES30.glUniformMatrix4fv(prog.loc("uVP"), 1, false, plan.viewProjection, 0)
        GLES30.glUniformMatrix4fv(prog.loc("uModel"), 1, false, c.model, 0)
        GLES30.glUniformMatrix3fv(prog.loc("uNormalMat"), 1, false, c.normal, 0)
        GLES30.glUniform3f(prog.loc("uKeyDir"), k.keyX, k.keyY, k.keyZ)
        GLES30.glUniform3f(prog.loc("uEye"), l.eyeX.toFloat(), l.eyeY.toFloat(), l.eyeZ.toFloat())
        GLES30.glUniform1f(prog.loc("uAlpha"), c.alpha)
    }

    private fun litDraw(run: LaunchRun, c: DrawCall, mesh: GlMesh, label: Boolean) {
        val k = run.params.tokens
        val p = lit!!
        common(p, run, c)
        GLES30.glUniform3fv(p.loc("uPal"), 10, pal, 0)
        GLES30.glUniform1f(p.loc("uKeyStrength"), k.keyStrength)
        GLES30.glUniform3f(p.loc("uAmbTint"), ambient[0], ambient[1], ambient[2])
        GLES30.glUniform1f(p.loc("uSky"), k.skyAmbient)
        GLES30.glUniform1f(p.loc("uGround"), k.groundAmbient)
        GLES30.glUniform4f(p.loc("uSpec"), k.specPower, k.specStrength, k.labelPower, k.labelStrength)
        GLES30.glUniform2f(p.loc("uRim"), k.rimStrength, k.rimPower)
        GLES30.glUniform1f(p.loc("uLed"), c.led)
        GLES30.glUniform1f(p.loc("uClipY"), c.clipY)
        GLES30.glUniform2f(p.loc("uLip"), k.lipShadeDp, k.lipShade)
        val has = label && c.hasLabel && labelTex != 0
        GLES30.glUniform1f(p.loc("uHasLabel"), if (has) 1f else 0f)
        GLES30.glUniform4f(p.loc("uCrop"), c.crop[0], c.crop[1], c.crop[2], c.crop[3])
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, if (has) labelTex else emptyTex)
        GLES30.glUniform1i(p.loc("uLabel"), 0)
        GLES30.glBindVertexArray(mesh.vao)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, mesh.count, GLES30.GL_UNSIGNED_INT, 0)
    }

    private fun cardDraw(run: LaunchRun, c: DrawCall) {
        val p = card!!
        common(p, run, c)
        GLES30.glUniform2f(p.loc("uSize"), c.w, c.h)
        GLES30.glUniform1f(p.loc("uRadius"), c.radius)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        // With no picture the card is the console's colour (a flat stand-in), still rounded and lit.
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, if (cardTex != 0) cardTex else standIn(run))
        GLES30.glUniform1i(p.loc("uTex"), 0)
        val q = quad!!
        GLES30.glBindVertexArray(q.vao)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, q.count, GLES30.GL_UNSIGNED_INT, 0)
    }

    private var standInTex = 0
    private var standInColor = 0

    /** A 1x1 texture in the console's colour, made once per colour. */
    private fun standIn(run: LaunchRun): Int {
        if (standInTex != 0 && standInColor == run.systemColor) return standInTex
        if (standInTex != 0) GLES30.glDeleteTextures(1, intArrayOf(standInTex), 0)
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        standInTex = ids[0]; standInColor = run.systemColor
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, standInTex)
        val b = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder())
        b.put(((run.systemColor shr 16) and 0xFF).toByte()).put(((run.systemColor shr 8) and 0xFF).toByte()).put((run.systemColor and 0xFF).toByte()).put(255.toByte()).position(0)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA, 1, 1, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, b)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        return standInTex
    }

    companion object {
        /** A view smaller than this in either direction is parked (1x1 dp). */
        const val MIN_SIZE = 64
        const val Q_DIM = 0
        const val Q_CARD = 1
        const val Q_CART = 2
        const val WATCH_FRAMES = 3
        /** Spots checked along each side of the card for one the slot plate leaves open. */
        const val CARD_SPOTS = 9
        /** Batches of queries that may be in flight at once. */
        const val BATCHES = 4
        /** The cartridge is judged only when this much of it (dp) is surely above the slot's clip line. */
        const val CLIP_MARGIN = 1f
        /** The first frames of a run are checked for driver errors (a call is cheap but not free). */
        const val ERROR_FRAMES = 240
    }
}

/**
 * Whether the depth test is on, kept across frames. [reset] turns it off (and says so to GL even if it believes it is off), which every frame
 * starts with: the dim and the shadows are drawn at depth 0, in front of every mesh, and must never write depth.
 */
internal class DepthState(private val apply: (Boolean) -> Unit) {
    var on = false
        private set
    fun want(value: Boolean) { if (value != on) { apply(value); on = value } }
    fun reset() { apply(false); on = false }
}

/** A draw check found the card or cartridge not drawn for several frames in a row. */
internal class DrawVerdict(message: String) : IllegalStateException(message)
