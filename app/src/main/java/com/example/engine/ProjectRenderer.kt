package com.example.engine

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Camera
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import android.util.LruCache
import com.example.data.ProjectRepository
import com.example.effects.EffectCatalog
import com.example.effects.EffectCategory
import com.example.effects.EvaluatedLayerState
import com.example.effects.KeyframeEvaluator
import com.example.engine.effects.EffectsPackEngine
import com.example.model.BlendModeType
import com.example.model.EffectInstance
import com.example.model.FillType
import com.example.model.GradientType
import com.example.model.LayerNode
import com.example.model.LayerType
import com.example.model.PatternKind
import com.example.model.ProjectAsset
import com.example.model.ProjectDocument
import com.example.model.StrokeCapStyle
import com.example.model.StrokeJoinStyle
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

class ProjectRenderer(private val repository: ProjectRepository) {

    private val imageCache = object : LruCache<String, Bitmap>(24) {}
    private val videoRetrieverCache = mutableMapOf<String, MediaMetadataRetriever>()

    fun renderFrame(
        project: ProjectDocument,
        timeMs: Long,
        targetWidth: Int,
        targetHeight: Int,
        fastPreview: Boolean = false
    ): Bitmap {
        val outW = targetWidth.coerceIn(64, 3840)
        val outH = targetHeight.coerceIn(64, 3840)
        val outBitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(outBitmap)

        // Draw composition background (transparent uses subtle dark checkerboard on preview if alpha == 0)
        val bgColor = project.backgroundColorArgb.toInt()
        if (Color.alpha(bgColor) == 0) {
            canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        } else {
            canvas.drawColor(bgColor)
        }

        val scaleX = outW.toFloat() / project.width.toFloat()
        val scaleY = outH.toFloat() / project.height.toFloat()

        // Evaluate active Camera layer if present
        val activeCamera = project.layers.firstOrNull {
            it.type == LayerType.CAMERA && it.visible && timeMs in it.startTimeMs..it.endTimeMs
        }
        val camState = activeCamera?.let { KeyframeEvaluator.evaluateLayer(it, timeMs, project.layers) }

        val beatTimes = project.markers.filter { it.isBeat }.map { it.timeMs }
        val assetsById = project.assets.associateBy { it.id }

        // Render visible active visual layers in bottom-to-top stack order
        val visualLayers = project.layers.filter { layer ->
            layer.visible &&
                layer.type != LayerType.AUDIO &&
                layer.type != LayerType.NULL &&
                layer.type != LayerType.CAMERA &&
                timeMs in layer.startTimeMs..layer.endTimeMs
        }

        var i = 0
        while (i < visualLayers.size) {
            val layer = visualLayers[i]
            val nextIsMask = (i + 1 < visualLayers.size && visualLayers[i + 1].isClippingMask)

            if (layer.isClippingMask) {
                i++
                continue
            }

            if (nextIsMask) {
                val maskLayer = visualLayers[i + 1]
                val groupBmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                val groupCanvas = Canvas(groupBmp)
                drawLayerOnCanvas(
                    groupCanvas, outBitmap, project, layer, timeMs, scaleX, scaleY,
                    camState, activeCamera, beatTimes, assetsById, fastPreview, 1f
                )
                val maskBmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                val maskCanvas = Canvas(maskBmp)
                drawLayerOnCanvas(
                    maskCanvas, null, project, maskLayer, timeMs, scaleX, scaleY,
                    camState, activeCamera, beatTimes, assetsById, fastPreview, 1f
                )
                groupCanvas.drawBitmap(maskBmp, 0f, 0f, Paint().apply {
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
                })
                maskBmp.recycle()
                canvas.drawBitmap(groupBmp, 0f, 0f, null)
                groupBmp.recycle()
                i += 2
            } else {
                drawLayerOnCanvas(
                    canvas, outBitmap, project, layer, timeMs, scaleX, scaleY,
                    camState, activeCamera, beatTimes, assetsById, fastPreview, 1f
                )
                i++
            }
        }

        // Apply Camera Focus Blur & Fog if Camera layer is active
        if (activeCamera != null && !fastPreview) {
            if (activeCamera.camera.blurAmount > 1f) {
                val blurred = EffectKernelsBlurGlow.fastBoxBlur(outBitmap, activeCamera.camera.blurAmount.roundToInt().coerceIn(1, 24), 1)
                canvas.drawBitmap(blurred, 0f, 0f, null)
                if (blurred !== outBitmap) blurred.recycle()
            }
            if (activeCamera.camera.fogAmount > 0.01f) {
                val fogCol = activeCamera.camera.fogColorArgb.toInt()
                val fogAlpha = (activeCamera.camera.fogAmount.coerceIn(0f, 1f) * 180).toInt()
                canvas.drawColor(Color.argb(fogAlpha, Color.red(fogCol), Color.green(fogCol), Color.blue(fogCol)))
            }
        }

        return outBitmap
    }

    private fun drawLayerOnCanvas(
        canvas: Canvas,
        backdrop: Bitmap?,
        project: ProjectDocument,
        layer: LayerNode,
        rawTimeMs: Long,
        scaleX: Float,
        scaleY: Float,
        camState: EvaluatedLayerState?,
        camLayer: LayerNode?,
        beatTimes: List<Long>,
        assetsById: Map<String, ProjectAsset>,
        fastPreview: Boolean,
        extraAlpha: Float
    ) {
        val timeMs = rawTimeMs

        val state = KeyframeEvaluator.evaluateLayer(layer, timeMs, project.layers)
        val alpha = (state.opacity * extraAlpha).coerceIn(0f, 1f)
        if (alpha <= 0.005f) return

        // Layer local canvas size (with dynamic padding derived from active glow/blur/shadow/stroke/warp bounds)
        val contentW = max(24f, state.width * scaleX)
        val contentH = max(24f, state.height * scaleY)
        val minScale = min(scaleX, scaleY).coerceAtLeast(0.2f)
        var fxPad = 0f
        for (eff in layer.effects) {
            if (!eff.enabled) continue
            val ep = KeyframeEvaluator.evaluateEffectParams(layer, eff, timeMs)
            val needed = when (eff.effectId) {
                "deep_glow", "dark_glow", "light_glow", "soft_glow", "warm_glow", "beat_glow" -> {
                    val r = ep.f("radius", 45f).coerceIn(0f, 400f)
                    r * 2.8f + 40f
                }
                "contour_gradient" -> ep.f("blur", 25f).coerceIn(0f, 400f) * 2.8f + 32f
                "drop_shadow" -> {
                    val blur = ep.f("blur", 20f).coerceIn(0f, 400f)
                    val dist = ep.f("distance", 20f).coerceIn(-2000f, 2000f)
                    blur * 2.8f + abs(dist) + 32f
                }
                "long_shadow", "radial_shadow" -> ep.f("length", 150f).coerceIn(0f, 1500f) * 1.2f + 32f
                "blur", "box_blur", "gaussian_blur", "inner_blur", "directional_blur", "motion_blur",
                "smear", "lens_blur", "mask_blur", "warp_blur", "mosaic", "sharpen", "unsharp_mask" -> {
                    val s = max(
                        ep.f("strength", 18f),
                        max(ep.f("length", 24f), max(abs(ep.f("velocity_x", 0f)), abs(ep.f("velocity_y", 0f))))
                    )
                    (max(s, ep.f("block_size", 16f)) * 2.6f + 24f).coerceAtMost(420f)
                }
                "zoom_blur", "chromatic_zoom_blur", "zoom_streaks", "spin_streaks", "linear_streaks",
                "streak_strips", "spin_blur", "vortex_blur", "true_motion_blur", "beat_blur" -> 72f
                "stroke_color" -> ep.f("width", 8f).coerceIn(0f, 200f) * 2.4f + 24f
                "rgb_split" -> abs(ep.f("distance", 10f)).coerceAtMost(500f) * 1.6f + 24f
                "beat_flash" -> 24f
                else -> when (EffectCatalog.byId(eff.effectId)?.category) {
                    EffectCategory.GLOW_LIGHT, EffectCategory.DISTORTION_WARP, EffectCategory.BLUR -> 72f
                    else -> 24f
                }
            }
            fxPad = max(fxPad, needed * minScale)
        }
        val strokePad = if (layer.stroke.enabled) state.strokeWidth * 1.5f + 12f else 0f
        val shadowPad = if (layer.shadow.enabled) (layer.shadow.blurRadius * 2.4f + max(abs(layer.shadow.offsetX), abs(layer.shadow.offsetY)) + 20f) else 0f
        val pad = max(16f, max(fxPad, max(strokePad, shadowPad))).coerceIn(16f, 520f)

        val bmpW = (contentW + pad * 2f).roundToInt().coerceIn(32, 2400)
        val bmpH = (contentH + pad * 2f).roundToInt().coerceIn(32, 2400)
        var layerBmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
        val lc = Canvas(layerBmp)
        lc.save()
        lc.translate(bmpW * 0.5f, bmpH * 0.5f)

        when (layer.type) {
            LayerType.SHAPE -> renderShapeLayer(lc, layer, state, contentW, contentH)
            LayerType.TEXT -> renderTextLayer(lc, layer, state, timeMs, contentW, contentH)
            LayerType.IMAGE -> renderImageLayer(lc, layer, assetsById[layer.assetId], contentW, contentH)
            LayerType.VIDEO -> renderVideoLayer(lc, layer, assetsById[layer.assetId], timeMs, contentW, contentH)
            LayerType.VECTOR -> renderVectorLayer(lc, layer, scaleX, scaleY)
            LayerType.GROUP -> renderGroupBadge(lc, contentW, contentH, state.fillColorArgb.toInt())
            else -> Unit
        }
        lc.restore()

        // Execute enabled effect stack in top-to-bottom order
        // On text layers the first enabled Text-category effect renders the layer's real text.
        val primaryTextEffectId = if (layer.type == LayerType.TEXT) {
            layer.effects.firstOrNull { it.enabled && EffectsPackEngine.isTextEffect(it.effectId) }?.id
        } else {
            null
        }
        for (effect in layer.effects) {
            if (!effect.enabled) continue
            val evalParams = KeyframeEvaluator.evaluateEffectParams(layer, effect, timeMs)
            val nextBmp = if (primaryTextEffectId != null && EffectsPackEngine.isTextEffect(effect.effectId)) {
                if (effect.id == primaryTextEffectId) {
                    EffectsPackEngine.renderTextEffect(
                        effectId = effect.effectId,
                        text = layer.text.text,
                        width = layerBmp.width,
                        height = layerBmp.height,
                        params = evalParams,
                        fallbackColorArgb = (state.fillColorArgb and 0xFFFFFFFFL).toInt(),
                        typeface = layerTextTypeface(layer)
                    ) ?: layerBmp
                } else {
                    layerBmp
                }
            } else {
                applySingleEffect(
                    src = layerBmp,
                    effect = effect,
                    params = evalParams,
                    state = state,
                    timeMs = timeMs,
                    layer = layer,
                    beatTimes = beatTimes,
                    backdrop = backdrop,
                    fastPreview = fastPreview
                )
            }
            if (nextBmp !== layerBmp) {
                layerBmp.recycle()
                layerBmp = nextBmp
            }
        }

        // Composite layer onto main canvas with full 2D/3D transform + blend mode
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            this.alpha = (alpha * 255).roundToInt().coerceIn(0, 255)
            xfermode = blendModeToXfermode(layer.blendMode)
        }

        canvas.save()
        if (camState != null && camLayer != null) {
            val cz = camLayer.camera.zoom.coerceIn(0.2f, 5f)
            val cx = canvas.width * 0.5f
            val cy = canvas.height * 0.5f
            canvas.translate(cx - (camState.x - project.width * 0.5f) * scaleX * cz, cy - (camState.y - project.height * 0.5f) * scaleY * cz)
            canvas.scale(cz, cz)
            canvas.rotate(-camState.rotationZ)
            canvas.translate(-cx, -cy)
        }

        val targetX = state.x * scaleX
        val targetY = state.y * scaleY
        canvas.translate(targetX, targetY)

        if (abs(state.rotationX) > 0.1f || abs(state.rotationY) > 0.1f) {
            val cam = Camera()
            val m = Matrix()
            cam.save()
            cam.rotateX(state.rotationX)
            cam.rotateY(state.rotationY)
            cam.getMatrix(m)
            cam.restore()
            canvas.concat(m)
        }

        canvas.rotate(state.rotationZ)
        val flipMul = if (layer.flipHorizontal) -1f else 1f
        canvas.scale(state.scaleX * flipMul, state.scaleY)
        if (abs(state.skewX) > 0.05f || abs(state.skewY) > 0.05f) {
            canvas.skew(
                kotlin.math.tan(Math.toRadians(state.skewX.toDouble())).toFloat(),
                kotlin.math.tan(Math.toRadians(state.skewY.toDouble())).toFloat()
            )
        }

        canvas.drawBitmap(layerBmp, -layerBmp.width * 0.5f, -layerBmp.height * 0.5f, paint)
        canvas.restore()
        layerBmp.recycle()
    }

    private fun renderShapeLayer(
        c: Canvas,
        layer: LayerNode,
        state: EvaluatedLayerState,
        w: Float,
        h: Float
    ) {
        val path = ShapePathBuilder.buildPath(
            shapeType = layer.shape.shapeType,
            w = w,
            h = h,
            cornerRadius = state.cornerRadius * (w / max(1f, layer.width)),
            points = layer.shape.points,
            innerRatio = layer.shape.innerRadiusRatio
        )

        if (layer.shadow.enabled) {
            val sp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = layer.shadow.colorArgb.toInt()
                maskFilter = BlurMaskFilter(layer.shadow.blurRadius.coerceAtLeast(1f), BlurMaskFilter.Blur.NORMAL)
            }
            c.save()
            c.translate(layer.shadow.offsetX, layer.shadow.offsetY)
            c.drawPath(path, sp)
            c.restore()
        }

        if (layer.fill.type != FillType.NONE) {
            val fp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                when (layer.fill.type) {
                    FillType.SOLID -> color = state.fillColorArgb.toInt()
                    FillType.GRADIENT -> {
                        val stops = layer.fill.gradientStops.sortedBy { it.position }
                        val colors = stops.map { it.colorArgb.toInt() }.toIntArray()
                        val positions = stops.map { it.position.coerceIn(0f, 1f) }.toFloatArray()
                        shader = when (layer.fill.gradientType) {
                            GradientType.LINEAR -> {
                                val rad = Math.toRadians(layer.fill.gradientAngleDeg.toDouble())
                                val dx = (cos(rad) * w * 0.5f).toFloat()
                                val dy = (sin(rad) * h * 0.5f).toFloat()
                                LinearGradient(-dx, -dy, dx, dy, colors, positions, Shader.TileMode.CLAMP)
                            }
                            GradientType.RADIAL -> RadialGradient(0f, 0f, max(w, h) * 0.5f, colors, positions, Shader.TileMode.CLAMP)
                            GradientType.SWEEP -> SweepGradient(0f, 0f, colors, positions)
                        }
                    }
                    FillType.PATTERN -> {
                        val tile = buildPatternBitmap(
                            layer.fill.patternKind,
                            layer.fill.patternPrimaryArgb.toInt(),
                            layer.fill.patternSecondaryArgb.toInt(),
                            (28f * layer.fill.patternScale).roundToInt().coerceIn(8, 96)
                        )
                        shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
                    }
                    FillType.NONE -> Unit
                }
            }
            c.drawPath(path, fp)
        }

        if (layer.stroke.enabled && state.strokeWidth > 0.1f) {
            val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                color = state.strokeColorArgb.toInt()
                strokeWidth = state.strokeWidth
                strokeCap = when (layer.stroke.cap) {
                    StrokeCapStyle.BUTT -> Paint.Cap.BUTT
                    StrokeCapStyle.ROUND -> Paint.Cap.ROUND
                    StrokeCapStyle.SQUARE -> Paint.Cap.SQUARE
                }
                strokeJoin = when (layer.stroke.join) {
                    StrokeJoinStyle.MITER -> Paint.Join.MITER
                    StrokeJoinStyle.ROUND -> Paint.Join.ROUND
                    StrokeJoinStyle.BEVEL -> Paint.Join.BEVEL
                }
            }
            val trimS = layer.stroke.trimStart.coerceIn(0f, 1f)
            val trimE = state.strokeTrimEnd.coerceIn(0f, 1f)
            if (trimS > 0.001f || trimE < 0.999f) {
                val pm = PathMeasure(path, false)
                val len = pm.length
                val sub = Path()
                pm.getSegment(len * trimS, len * trimE, sub, true)
                c.drawPath(sub, strokePaint)
            } else {
                c.drawPath(path, strokePaint)
            }
        }
    }

    private fun renderTextLayer(
        c: Canvas,
        layer: LayerNode,
        state: EvaluatedLayerState,
        timeMs: Long,
        w: Float,
        h: Float
    ) {
        val displayText = layer.text.text
        val letterSpacing = layer.text.letterSpacing
        val lineSpacing = layer.text.lineHeightMultiplier

        val scaleFactor = w / max(1f, layer.width)
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = state.fillColorArgb.toInt()
            textSize = (layer.text.fontSizeSp * scaleFactor * 1.35f).coerceIn(12f, 360f)
            typeface = when {
                layer.text.bold && layer.text.italic -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC)
                layer.text.bold -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                layer.text.italic -> Typeface.create(Typeface.SANS_SERIF, Typeface.ITALIC)
                else -> Typeface.SANS_SERIF
            }
            textAlign = when (layer.text.align) {
                -1 -> Paint.Align.LEFT
                1 -> Paint.Align.RIGHT
                else -> Paint.Align.CENTER
            }
            this.letterSpacing = letterSpacing
        }

        val lines = displayText.split("\n")
        val lh = tp.fontSpacing * lineSpacing
        val startY = -((lines.size - 1) * lh) * 0.5f - (tp.descent() + tp.ascent()) * 0.5f
        val xPos = when (layer.text.align) {
            -1 -> -w * 0.45f
            1 -> w * 0.45f
            else -> 0f
        }
        lines.forEachIndexed { idx, line ->
            val y = startY + idx * lh
            if (layer.shadow.enabled) {
                val sp = Paint(tp).apply {
                    color = layer.shadow.colorArgb.toInt()
                    maskFilter = BlurMaskFilter(layer.shadow.blurRadius.coerceAtLeast(1f), BlurMaskFilter.Blur.NORMAL)
                }
                c.drawText(line, xPos + layer.shadow.offsetX, y + layer.shadow.offsetY, sp)
            }
            c.drawText(line, xPos, y, tp)
            if (layer.stroke.enabled && state.strokeWidth > 0.1f) {
                val st = Paint(tp).apply {
                    style = Paint.Style.STROKE
                    color = state.strokeColorArgb.toInt()
                    strokeWidth = state.strokeWidth
                }
                c.drawText(line, xPos, y, st)
            }
        }
    }

    private fun renderImageLayer(c: Canvas, layer: LayerNode, asset: ProjectAsset?, w: Float, h: Float) {
        if (asset == null) return
        val file = repository.resolveAssetFile(asset)
        if (!file.exists()) return
        val bmp = imageCache.get(asset.id) ?: BitmapFactory.decodeFile(file.absolutePath)?.also {
            imageCache.put(asset.id, it)
        } ?: return
        val dst = RectF(-w * 0.5f, -h * 0.5f, w * 0.5f, h * 0.5f)
        c.drawBitmap(bmp, null, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
    }

    private fun renderVideoLayer(
        c: Canvas,
        layer: LayerNode,
        asset: ProjectAsset?,
        timeMs: Long,
        w: Float,
        h: Float
    ) {
        if (asset == null) return
        val file = repository.resolveAssetFile(asset)
        if (!file.exists()) return
        val retriever = videoRetrieverCache.getOrPut(asset.id) {
            MediaMetadataRetriever().apply { setDataSource(file.absolutePath) }
        }
        val frameTimeUs = ((timeMs - layer.startTimeMs).coerceAtLeast(0L)) * 1000L
        val frame = runCatching {
            retriever.getFrameAtTime(frameTimeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        }.getOrNull()
        if (frame != null) {
            val dst = RectF(-w * 0.5f, -h * 0.5f, w * 0.5f, h * 0.5f)
            c.drawBitmap(frame, null, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            frame.recycle()
        }
    }

    private fun renderVectorLayer(c: Canvas, layer: LayerNode, sx: Float, sy: Float) {
        for (vp in layer.vectorPaths) {
            if (vp.points.size < 2) continue
            val p = Path()
            vp.points.forEachIndexed { idx, pt ->
                val px = (pt.x - layer.x) * sx
                val py = (pt.y - layer.y) * sy
                if (idx == 0) p.moveTo(px, py) else p.lineTo(px, py)
            }
            if (vp.closed) p.close()
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                color = vp.colorArgb.toInt()
                strokeWidth = vp.width * min(sx, sy)
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            c.drawPath(p, paint)
        }
    }

    private fun renderGroupBadge(c: Canvas, w: Float, h: Float, col: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = col
            strokeWidth = 3f
            pathEffect = DashPathEffect(floatArrayOf(12f, 8f), 0f)
        }
        c.drawRoundRect(-w * 0.5f, -h * 0.5f, w * 0.5f, h * 0.5f, 16f, 16f, p)
    }

    private fun layerTextTypeface(layer: LayerNode): Typeface? {
        val bold = layer.text.bold
        val italic = layer.text.italic
        if (!bold && !italic) return null
        val style = when {
            bold && italic -> Typeface.BOLD_ITALIC
            bold -> Typeface.BOLD
            else -> Typeface.ITALIC
        }
        return Typeface.create(Typeface.SANS_SERIF, style)
    }

    private fun applySingleEffect(
        src: Bitmap,
        effect: EffectInstance,
        params: Map<String, com.example.model.EffectParamValue>,
        state: EvaluatedLayerState,
        timeMs: Long,
        layer: LayerNode,
        beatTimes: List<Long>,
        backdrop: Bitmap?,
        fastPreview: Boolean
    ): Bitmap {
        EffectsPackEngine.apply(
            effectId = effect.effectId,
            src = src,
            params = params,
            timeMs = timeMs,
            beatTimes = beatTimes
        )?.let { return it }

        // Legacy fallback for projects saved with effect ids that are not part of the current catalog.
        EffectKernelsColor.applyColorOrMatteEffect(
            src = src,
            effectId = effect.effectId,
            params = params,
            timeMs = timeMs,
            layerStartMs = layer.startTimeMs,
            layerEndMs = layer.endTimeMs,
            backdrop = backdrop
        )?.let { return it }

        EffectKernelsBlurGlow.applyBlurOrGlowEffect(
            src = src,
            effectId = effect.effectId,
            params = params,
            layerState = state,
            timeMs = timeMs,
            beatTimes = beatTimes,
            fastPreview = fastPreview
        )?.let { return it }

        EffectKernelsWarpProcedural3D.applyEffect(
            src = src,
            effectId = effect.effectId,
            params = params,
            timeMs = timeMs,
            fastPreview = fastPreview
        )?.let { return it }

        return src
    }

    private fun blendModeToXfermode(mode: BlendModeType): PorterDuffXfermode? = when (mode) {
        BlendModeType.NORMAL -> null
        BlendModeType.DARKEN -> PorterDuffXfermode(PorterDuff.Mode.DARKEN)
        BlendModeType.MULTIPLY -> PorterDuffXfermode(PorterDuff.Mode.MULTIPLY)
        BlendModeType.LIGHTEN -> PorterDuffXfermode(PorterDuff.Mode.LIGHTEN)
        BlendModeType.SCREEN -> PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        BlendModeType.ADD, BlendModeType.COLOR_DODGE -> PorterDuffXfermode(PorterDuff.Mode.ADD)
        BlendModeType.OVERLAY, BlendModeType.SOFT_LIGHT, BlendModeType.HARD_LIGHT -> PorterDuffXfermode(PorterDuff.Mode.OVERLAY)
        BlendModeType.MASK_SUBTRACT -> PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
        else -> PorterDuffXfermode(PorterDuff.Mode.SRC_OVER)
    }

    private fun buildPatternBitmap(kind: PatternKind, c1: Int, c2: Int, size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(c2)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c1 }
        when (kind) {
            PatternKind.CHECKER -> {
                val h = size * 0.5f
                c.drawRect(0f, 0f, h, h, p)
                c.drawRect(h, h, size.toFloat(), size.toFloat(), p)
            }
            PatternKind.STRIPES -> {
                c.drawRect(0f, 0f, size * 0.5f, size.toFloat(), p)
            }
            PatternKind.DOTS -> {
                c.drawCircle(size * 0.5f, size * 0.5f, size * 0.28f, p)
            }
            PatternKind.GRID -> {
                p.strokeWidth = max(2f, size * 0.12f)
                c.drawLine(0f, 0f, size.toFloat(), 0f, p)
                c.drawLine(0f, 0f, 0f, size.toFloat(), p)
            }
        }
        return bmp
    }

    fun release() {
        imageCache.evictAll()
        videoRetrieverCache.values.forEach { runCatching { it.release() } }
        videoRetrieverCache.clear()
    }

    private fun Int.absoluteValue(): Int = abs(this)
}
