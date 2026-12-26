package com.railtrace.app.ui.map

import android.content.Context
import android.opengl.Matrix
import android.view.Choreographer
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.TextureView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.google.android.filament.EntityManager
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.Skybox
import com.google.android.filament.utils.ModelViewer
import com.google.android.filament.utils.Utils
import com.railtrace.app.journey.JourneyPath
import com.railtrace.app.journey.TrainMotion
import java.nio.ByteBuffer
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

internal fun trainAsset(type: String): String = when (type.lowercase(Locale.ROOT)) {
    "vb", "vbs", "namo" -> "streamlined"
    "sub", "emu", "memu", "demu", "pass" -> "suburban"
    else -> "express"
}

@Composable
internal fun TrainScene(
    model: ByteArray,
    path: JourneyPath,
    km: Double,
    motion: TrainMotion?,
    recenter: Int,
    reducedMotion: Boolean,
    visible: Boolean,
    modifier: Modifier = Modifier,
) {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    var failed by remember(model) { mutableStateOf(false) }
    Box(modifier) {
        AndroidView(
            factory = { context -> RailModelView(context, model) { failed = true } },
            update = { view ->
                view.update(path, km, motion, recenter, reducedMotion, visible && lifecycle.isAtLeast(Lifecycle.State.RESUMED))
            },
            modifier = Modifier.fillMaxSize().semantics {
                contentDescription = "3D train. Drag left or right to orbit and pinch to zoom."
            },
        )
        if (failed) {
            Text("3D unavailable on this device. Full route is available.", Modifier.align(Alignment.Center))
        }
    }
}

/** Filament renders the editable GLB meshes. Each coach and track panel has its own transform. */
private class RailModelView(
    context: Context,
    private val model: ByteArray,
    private val onFailure: () -> Unit,
) : TextureView(context), Choreographer.FrameCallback {
    private var viewer: ModelViewer? = null
    private var sky: Skybox? = null
    private var ambient: IndirectLight? = null
    private var fillLight = 0
    private val coach = IntArray(3)
    private val axle = IntArray(6)
    private val panels = IntArray(22)
    private var station = 0
    private var ground = 0
    private var path: JourneyPath? = null
    private var targetKm = 0.0
    private var displayedKm = Double.NaN
    private var stationVisible = false
    private var reduced = false
    private var resumed = false
    private var scheduled = false
    private var warmFrames = 3
    private var orbit = 1.12
    private var pitch = .59
    private var distance = 13.4
    private var lastX = 0f
    private var lastY = 0f
    private var resetId = -1
    private var lastFrame = 0L
    private var lastSceneKm = Double.NaN
    private var lastSceneStation = false
    private val transform = FloatArray(16)

    private val scaler = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            distance = (distance / detector.scaleFactor).coerceIn(4.8, 23.0)
            scheduleFrame()
            return true
        }
    })

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        try {
            Utils.init()
            val view = ModelViewer(this, manipulator = null)
            viewer = view
            view.renderer.clearOptions = view.renderer.clearOptions.apply {
                clear = true
                clearColor = doubleArrayOf(.025, .052, .075, 1.0)
            }
            sky = Skybox.Builder().color(.025f, .052f, .075f, 1f).build(view.engine)
            view.scene.skybox = sky
            ambient = IndirectLight.Builder().irradiance(1, floatArrayOf(.36f, .45f, .60f))
                .intensity(21_000f).build(view.engine)
            view.scene.indirectLight = ambient
            val lights = view.engine.lightManager
            lights.setDirection(lights.getInstance(view.light), -.55f, -1f, .47f)
            lights.setIntensity(lights.getInstance(view.light), 86_000f)
            fillLight = EntityManager.get().create()
            LightManager.Builder(LightManager.Type.DIRECTIONAL)
                .color(.54f, .72f, 1f).intensity(26_000f).direction(.15f, -.45f, -.86f)
                .build(view.engine, fillLight)
            view.scene.addEntity(fillLight)
            view.loadModelGlb(ByteBuffer.wrap(model))
            val asset = requireNotNull(view.asset)
            coach.indices.forEach { coach[it] = asset.getFirstEntityByName("Vehicle$it") }
            axle.indices.forEach { axle[it] = asset.getFirstEntityByName("Wheel${it / 2}_${it % 2}") }
            panels.indices.forEach { panels[it] = asset.getFirstEntityByName("Panel${it.toString().padStart(2, '0')}") }
            station = asset.getFirstEntityByName("Station")
            ground = asset.getFirstEntityByName("Scenic ground")
            warmFrames = 3
            lastSceneKm = Double.NaN
            scheduleFrame()
        } catch (_: Exception) {
            onFailure()
        } catch (_: LinkageError) {
            onFailure()
        }
    }

    fun update(newPath: JourneyPath, km: Double, motion: TrainMotion?, recenter: Int, reduce: Boolean, active: Boolean) {
        val atStation = motion == TrainMotion.STATION_STOP || motion == TrainMotion.ESTIMATED_STOP
        val changed = path !== newPath || targetKm != km || stationVisible != atStation || resetId != recenter ||
            resumed != active || reduce != reduced
        path = newPath
        targetKm = km
        stationVisible = atStation
        reduced = reduce
        resumed = active
        if (recenter != resetId) {
            resetId = recenter
            orbit = 1.12
            pitch = .59
            distance = 13.4
        }
        if (!resumed) pauseFrames() else if (changed) scheduleFrame()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaler.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_UP -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                lastX = event.x
                lastY = event.y
            }
            MotionEvent.ACTION_MOVE -> {
                if (!scaler.isInProgress && event.pointerCount == 1) {
                    orbit = (orbit - (event.x - lastX) * .011) % (Math.PI * 2)
                    pitch = (pitch - (event.y - lastY) * .007).coerceIn(.12, 1.48)
                }
                lastX = event.x
                lastY = event.y
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> parent?.requestDisallowInterceptTouchEvent(false)
        }
        scheduleFrame()
        return true
    }

    private fun scheduleFrame() {
        if (scheduled || !resumed || viewer == null || !isAttachedToWindow) return
        scheduled = true
        Choreographer.getInstance().postFrameCallback(this)
    }

    private fun pauseFrames() {
        if (scheduled) Choreographer.getInstance().removeFrameCallback(this)
        scheduled = false
        lastFrame = 0L
    }

    override fun doFrame(frameTimeNanos: Long) {
        scheduled = false
        val view = viewer ?: return
        if (!resumed) return
        if (!reduced && lastFrame != 0L && frameTimeNanos - lastFrame < 24_000_000L) {
            scheduleFrame()
            return
        }
        val seconds = if (lastFrame == 0L) 0.05 else (frameTimeNanos - lastFrame) / 1_000_000_000.0
        lastFrame = frameTimeNanos
        // Registration/correction arrives in discrete updates. Move only toward a reported or estimated target.
        displayedKm = if (!displayedKm.isFinite() || reduced || kotlin.math.abs(targetKm - displayedKm) > 1.0 ||
            kotlin.math.abs(targetKm - displayedKm) < .0004) targetKm
        else displayedKm + (targetKm - displayedKm) * (seconds * 3.3).coerceIn(0.0, 1.0)
        if (lastSceneKm != displayedKm || lastSceneStation != stationVisible) {
            updateTrack(view, displayedKm)
            lastSceneKm = displayedKm
            lastSceneStation = stationVisible
        }
        val cameraX = cos(orbit) * cos(pitch) * distance - 2.15
        val cameraZ = sin(orbit) * cos(pitch) * distance
        val cameraY = sin(pitch) * distance + .72
        view.camera.lookAt(cameraX, cameraY, cameraZ, -2.15, .48, 0.0, 0.0, 1.0, 0.0)
        if (view.render(frameTimeNanos) && view.progress >= 1f && warmFrames > 0) warmFrames--
        val traveling = !reduced && kotlin.math.abs(targetKm - displayedKm) >= .0004
        if (traveling || warmFrames > 0) scheduleFrame() else lastFrame = 0L
    }

    private fun updateTrack(view: ModelViewer, km: Double) {
        val route = path ?: return
        val center = route.pointAt(km.coerceIn(route.firstKm, route.totalKm)) ?: return
        val radians = Math.toRadians(center.heading)
        val lonScale = cos(Math.toRadians(center.lat)) * 111.32
        val alongE = sin(radians)
        val alongN = cos(radians)
        val unitsPerKm = 40.0

        fun place(entity: Int, offset: Double, lift: Float = 0f) {
            if (entity == 0) return
            val wanted = km + offset / unitsPerKm
            val bounded = wanted.coerceIn(route.firstKm, route.totalKm)
            val point = route.pointAt(bounded) ?: return
            val rad = Math.toRadians(point.heading)
            val tail = wanted - bounded
            val east = (point.lng - center.lng) * lonScale + sin(rad) * tail
            val north = (point.lat - center.lat) * 111.32 + cos(rad) * tail
            val x = (east * alongE + north * alongN) * unitsPerKm
            val z = (east * alongN - north * alongE) * unitsPerKm
            val manager = view.engine.transformManager
            val instance = manager.getInstance(entity)
            if (instance == 0) return
            Matrix.setIdentityM(transform, 0)
            Matrix.translateM(transform, 0, x.toFloat(), lift, z.toFloat())
            Matrix.rotateM(transform, 0, (center.heading - point.heading).toFloat(), 0f, 1f, 0f)
            manager.setTransform(instance, transform)
        }

        coach.forEachIndexed { index, entity -> place(entity, -index * 2.53) }
        val radiansTurned = (km * unitsPerKm / .184) % (2 * Math.PI)
        val degrees = Math.toDegrees(radiansTurned).toFloat()
        val manager = view.engine.transformManager
        axle.forEachIndexed { index, entity ->
            if (entity != 0) {
                Matrix.setIdentityM(transform, 0)
                Matrix.translateM(transform, 0, if (index % 2 == 0) -.73f else .73f, .206f, 0f)
                Matrix.rotateM(transform, 0, -degrees, 0f, 0f, 1f)
                manager.setTransform(manager.getInstance(entity), transform)
            }
        }
        // Anchor panels to track distance so sleepers pass the train as it moves.
        val phase = (km * unitsPerKm) % 1.0
        panels.forEachIndexed { index, entity -> place(entity, index - 10.0 - phase) }
        place(station, 0.0, if (stationVisible) 0f else -30f)
        // Keep the scenery centered in local coordinates under the changing track.
        if (ground != 0) {
            Matrix.setIdentityM(transform, 0)
            Matrix.translateM(transform, 0, -2f, -.24f, 0f)
            manager.setTransform(manager.getInstance(ground), transform)
        }
    }

    override fun onDetachedFromWindow() {
        pauseFrames()
        viewer?.let { view ->
            view.scene.skybox = null
            view.scene.indirectLight = null
            sky?.let { view.engine.destroySkybox(it) }
            ambient?.let { view.engine.destroyIndirectLight(it) }
            if (fillLight != 0) {
                view.scene.removeEntity(fillLight)
                view.engine.destroyEntity(fillLight)
                EntityManager.get().destroy(fillLight)
            }
        }
        viewer = null
        sky = null
        ambient = null
        fillLight = 0
        // ModelViewer releases its engine through its attached-state listener.
        super.onDetachedFromWindow()
    }
}
