package com.example.model

import org.json.JSONArray
import org.json.JSONObject

object ProjectJsonCodec {
    const val SCHEMA_VERSION = 1

    fun encode(project: ProjectDocument, pretty: Boolean = true): String {
        val root = toJsonObject(project)
        return if (pretty) root.toString(2) else root.toString()
    }

    fun decode(jsonString: String): ProjectDocument {
        val root = JSONObject(jsonString)
        if (!root.has("id") || !root.has("name") || !root.has("layers")) {
            throw IllegalArgumentException("Invalid AI Motion project JSON: missing required fields.")
        }
        val width = root.optInt("width", 1080)
        val height = root.optInt("height", 1920)
        val fps = root.optInt("fps", 30)
        if (width !in 64..4320 || height !in 64..4320) {
            throw IllegalArgumentException("Project dimensions out of supported range (64..4320).")
        }
        if (fps !in 1..120) {
            throw IllegalArgumentException("Project frame rate out of supported range (1..120).")
        }
        return ProjectDocument(
            id = root.getString("id"),
            name = root.getString("name"),
            width = width,
            height = height,
            fps = fps,
            durationMs = root.optLong("durationMs", 5000L).coerceAtLeast(500L),
            backgroundColorArgb = parseColorLong(root, "backgroundColorArgb", 0xFF000000),
            revision = root.optInt("revision", 1),
            pinned = root.optBoolean("pinned", false),
            lastOpenedAtMs = root.optLong("lastOpenedAtMs", System.currentTimeMillis()),
            assets = decodeAssets(root.optJSONArray("assets")),
            markers = decodeMarkers(root.optJSONArray("markers")),
            layers = decodeLayers(root.optJSONArray("layers")),
            aiHistory = decodeAiHistory(root.optJSONArray("aiHistory"))
        )
    }

    fun toSummary(project: ProjectDocument): ProjectSummary {
        val topVisual = project.layers.firstOrNull {
            it.type == LayerType.SHAPE || it.type == LayerType.TEXT || it.type == LayerType.VECTOR
        }
        val previewColor = topVisual?.fill?.solidColorArgb ?: project.backgroundColorArgb
        val previewShape = if (topVisual?.type == LayerType.SHAPE) topVisual.shape.shapeType else null
        return ProjectSummary(
            id = project.id,
            name = project.name,
            width = project.width,
            height = project.height,
            fps = project.fps,
            durationMs = project.durationMs,
            backgroundColorArgb = project.backgroundColorArgb,
            pinned = project.pinned,
            lastOpenedAtMs = project.lastOpenedAtMs,
            layerCount = project.layers.size,
            previewColorArgb = previewColor,
            previewShape = previewShape
        )
    }

    private fun toJsonObject(p: ProjectDocument): JSONObject = JSONObject().apply {
        put("schemaVersion", SCHEMA_VERSION)
        put("id", p.id)
        put("name", p.name)
        put("width", p.width)
        put("height", p.height)
        put("fps", p.fps)
        put("durationMs", p.durationMs)
        put("backgroundColorArgb", p.backgroundColorArgb)
        put("revision", p.revision)
        put("pinned", p.pinned)
        put("lastOpenedAtMs", p.lastOpenedAtMs)
        put("assets", JSONArray().apply { p.assets.forEach { put(encodeAsset(it)) } })
        put("markers", JSONArray().apply { p.markers.forEach { put(encodeMarker(it)) } })
        put("layers", JSONArray().apply { p.layers.forEach { put(encodeLayer(it)) } })
        put("aiHistory", JSONArray().apply { p.aiHistory.forEach { put(encodeAiHistory(it)) } })
    }

    private fun encodeAsset(a: ProjectAsset): JSONObject = JSONObject().apply {
        put("id", a.id)
        put("name", a.name)
        put("relativePath", a.relativePath)
        put("sha256", a.sha256)
        put("mimeType", a.mimeType)
        put("width", a.width)
        put("height", a.height)
        put("durationMs", a.durationMs)
    }

    private fun decodeAssets(arr: JSONArray?): List<ProjectAsset> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            ProjectAsset(
                id = o.getString("id"),
                name = o.optString("name", "Asset"),
                relativePath = o.getString("relativePath"),
                sha256 = o.optString("sha256", ""),
                mimeType = o.optString("mimeType", "application/octet-stream"),
                width = o.optInt("width", 0),
                height = o.optInt("height", 0),
                durationMs = o.optLong("durationMs", 0L)
            )
        }
    }

    private fun encodeMarker(m: TimelineMarker): JSONObject = JSONObject().apply {
        put("id", m.id)
        put("timeMs", m.timeMs)
        put("label", m.label)
        put("isBeat", m.isBeat)
    }

    private fun decodeMarkers(arr: JSONArray?): List<TimelineMarker> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            TimelineMarker(
                id = o.getString("id"),
                timeMs = o.optLong("timeMs", 0L),
                label = o.optString("label", "Beat"),
                isBeat = o.optBoolean("isBeat", true)
            )
        }
    }

    private fun encodeAiHistory(h: AiVersionEntry): JSONObject = JSONObject().apply {
        put("id", h.id)
        put("prompt", h.prompt)
        put("timestampMs", h.timestampMs)
        put("changeCount", h.changeCount)
        put("summary", h.summary)
        put("snapshotJson", h.snapshotJson)
    }

    private fun decodeAiHistory(arr: JSONArray?): List<AiVersionEntry> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            AiVersionEntry(
                id = o.getString("id"),
                prompt = o.optString("prompt", ""),
                timestampMs = o.optLong("timestampMs", 0L),
                changeCount = o.optInt("changeCount", 0),
                summary = o.optString("summary", ""),
                snapshotJson = o.optString("snapshotJson", "")
            )
        }
    }

    private fun encodeLayer(l: LayerNode): JSONObject = JSONObject().apply {
        put("id", l.id)
        put("name", l.name)
        put("type", l.type.name)
        put("startTimeMs", l.startTimeMs)
        put("endTimeMs", l.endTimeMs)
        put("speed", l.speed.toDouble())
        put("x", l.x.toDouble())
        put("y", l.y.toDouble())
        put("z", l.z.toDouble())
        put("width", l.width.toDouble())
        put("height", l.height.toDouble())
        put("rotationX", l.rotationX.toDouble())
        put("rotationY", l.rotationY.toDouble())
        put("rotationZ", l.rotationZ.toDouble())
        put("scaleX", l.scaleX.toDouble())
        put("scaleY", l.scaleY.toDouble())
        put("skewX", l.skewX.toDouble())
        put("skewY", l.skewY.toDouble())
        put("pivotX", l.pivotX.toDouble())
        put("pivotY", l.pivotY.toDouble())
        put("opacity", l.opacity.toDouble())
        put("blendMode", l.blendMode.name)
        put("flipHorizontal", l.flipHorizontal)
        put("fill", encodeFill(l.fill))
        put("stroke", encodeStroke(l.stroke))
        put("shadow", encodeShadow(l.shadow))
        put("shape", encodeShape(l.shape))
        put("text", encodeText(l.text))
        put("vectorPaths", JSONArray().apply {
            l.vectorPaths.forEach { path ->
                put(JSONObject().apply {
                    put("colorArgb", path.colorArgb)
                    put("width", path.width.toDouble())
                    put("closed", path.closed)
                    put("points", JSONArray().apply {
                        path.points.forEach { pt ->
                            put(JSONObject().apply {
                                put("x", pt.x.toDouble())
                                put("y", pt.y.toDouble())
                            })
                        }
                    })
                })
            }
        })
        put("audio", JSONObject().apply {
            put("volume", l.audio.volume.toDouble())
            put("fadeInMs", l.audio.fadeInMs)
            put("fadeOutMs", l.audio.fadeOutMs)
            put("sourceStartMs", l.audio.sourceStartMs)
            put("muted", l.audio.muted)
            put("waveformSamples", JSONArray().apply { l.audio.waveformSamples.forEach { put(it.toDouble()) } })
        })
        put("camera", JSONObject().apply {
            put("zoom", l.camera.zoom.toDouble())
            put("focusDistance", l.camera.focusDistance.toDouble())
            put("blurAmount", l.camera.blurAmount.toDouble())
            put("fogAmount", l.camera.fogAmount.toDouble())
            put("fogColorArgb", l.camera.fogColorArgb)
        })
        if (l.assetId != null) put("assetId", l.assetId)
        put("visible", l.visible)
        put("locked", l.locked)
        put("isClippingMask", l.isClippingMask)
        if (l.parentId != null) put("parentId", l.parentId)
        put("effects", JSONArray().apply { l.effects.forEach { put(encodeEffect(it)) } })
        put("keyframes", JSONArray().apply { l.keyframes.forEach { put(encodeKeyframe(it)) } })
    }

    private fun decodeLayers(arr: JSONArray?): List<LayerNode> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            LayerNode(
                id = o.getString("id"),
                name = o.optString("name", "Layer"),
                type = enumOrDefault(o.optString("type"), LayerType.SHAPE),
                startTimeMs = o.optLong("startTimeMs", 0L),
                endTimeMs = o.optLong("endTimeMs", 5000L),
                speed = o.optDouble("speed", 1.0).toFloat().coerceIn(0.25f, 4f),
                x = o.optDouble("x", 540.0).toFloat(),
                y = o.optDouble("y", 960.0).toFloat(),
                z = o.optDouble("z", 0.0).toFloat(),
                width = o.optDouble("width", 200.0).toFloat(),
                height = o.optDouble("height", 200.0).toFloat(),
                rotationX = o.optDouble("rotationX", 0.0).toFloat(),
                rotationY = o.optDouble("rotationY", 0.0).toFloat(),
                rotationZ = o.optDouble("rotationZ", 0.0).toFloat(),
                scaleX = o.optDouble("scaleX", 1.0).toFloat(),
                scaleY = o.optDouble("scaleY", 1.0).toFloat(),
                skewX = o.optDouble("skewX", 0.0).toFloat(),
                skewY = o.optDouble("skewY", 0.0).toFloat(),
                pivotX = o.optDouble("pivotX", 0.0).toFloat(),
                pivotY = o.optDouble("pivotY", 0.0).toFloat(),
                opacity = o.optDouble("opacity", 1.0).toFloat(),
                blendMode = enumOrDefault(o.optString("blendMode"), BlendModeType.NORMAL),
                flipHorizontal = o.optBoolean("flipHorizontal", false),
                fill = decodeFill(o.optJSONObject("fill")),
                stroke = decodeStroke(o.optJSONObject("stroke")),
                shadow = decodeShadow(o.optJSONObject("shadow")),
                shape = decodeShape(o.optJSONObject("shape")),
                text = decodeText(o.optJSONObject("text")),
                vectorPaths = decodeVectorPaths(o.optJSONArray("vectorPaths")),
                audio = decodeAudio(o.optJSONObject("audio")),
                camera = decodeCamera(o.optJSONObject("camera")),
                assetId = if (o.isNull("assetId")) null else o.optString("assetId").takeIf { it.isNotEmpty() },
                visible = o.optBoolean("visible", true),
                locked = o.optBoolean("locked", false),
                isClippingMask = o.optBoolean("isClippingMask", false),
                parentId = if (o.isNull("parentId")) null else o.optString("parentId").takeIf { it.isNotEmpty() },
                effects = decodeEffects(o.optJSONArray("effects")),
                keyframes = decodeKeyframes(o.optJSONArray("keyframes"))
            )
        }
    }

    private fun encodeFill(f: FillSpec): JSONObject = JSONObject().apply {
        put("type", f.type.name)
        put("solidColorArgb", f.solidColorArgb)
        put("gradientType", f.gradientType.name)
        put("gradientAngleDeg", f.gradientAngleDeg.toDouble())
        put("gradientStops", JSONArray().apply {
            f.gradientStops.forEach { s ->
                put(JSONObject().apply {
                    put("position", s.position.toDouble())
                    put("colorArgb", s.colorArgb)
                })
            }
        })
        put("patternKind", f.patternKind.name)
        put("patternPrimaryArgb", f.patternPrimaryArgb)
        put("patternSecondaryArgb", f.patternSecondaryArgb)
        put("patternScale", f.patternScale.toDouble())
    }

    private fun decodeFill(o: JSONObject?): FillSpec {
        if (o == null) return FillSpec()
        val stopsArr = o.optJSONArray("gradientStops")
        val stops = if (stopsArr != null && stopsArr.length() >= 2) {
            (0 until stopsArr.length()).map { i ->
                val s = stopsArr.getJSONObject(i)
                GradientStop(
                    position = s.optDouble("position", 0.0).toFloat(),
                    colorArgb = parseColorLong(s, "colorArgb", 0xFFFFFFFF)
                )
            }
        } else {
            FillSpec().gradientStops
        }
        return FillSpec(
            type = enumOrDefault(o.optString("type"), FillType.SOLID),
            solidColorArgb = parseColorLong(o, "solidColorArgb", 0xFFC56F8D),
            gradientType = enumOrDefault(o.optString("gradientType"), GradientType.LINEAR),
            gradientAngleDeg = o.optDouble("gradientAngleDeg", 45.0).toFloat(),
            gradientStops = stops,
            patternKind = enumOrDefault(o.optString("patternKind"), PatternKind.CHECKER),
            patternPrimaryArgb = parseColorLong(o, "patternPrimaryArgb", 0xFFFFFFFF),
            patternSecondaryArgb = parseColorLong(o, "patternSecondaryArgb", 0xFF242635),
            patternScale = o.optDouble("patternScale", 1.0).toFloat()
        )
    }

    private fun encodeStroke(s: StrokeSpec): JSONObject = JSONObject().apply {
        put("enabled", s.enabled)
        put("colorArgb", s.colorArgb)
        put("width", s.width.toDouble())
        put("cap", s.cap.name)
        put("join", s.join.name)
        put("trimStart", s.trimStart.toDouble())
        put("trimEnd", s.trimEnd.toDouble())
        put("borderInside", s.borderInside)
    }

    private fun decodeStroke(o: JSONObject?): StrokeSpec {
        if (o == null) return StrokeSpec()
        return StrokeSpec(
            enabled = o.optBoolean("enabled", false),
            colorArgb = parseColorLong(o, "colorArgb", 0xFFFFFFFF),
            width = o.optDouble("width", 4.0).toFloat(),
            cap = enumOrDefault(o.optString("cap"), StrokeCapStyle.ROUND),
            join = enumOrDefault(o.optString("join"), StrokeJoinStyle.ROUND),
            trimStart = o.optDouble("trimStart", 0.0).toFloat(),
            trimEnd = o.optDouble("trimEnd", 1.0).toFloat(),
            borderInside = o.optBoolean("borderInside", false)
        )
    }

    private fun encodeShadow(s: ShadowSpec): JSONObject = JSONObject().apply {
        put("enabled", s.enabled)
        put("colorArgb", s.colorArgb)
        put("blurRadius", s.blurRadius.toDouble())
        put("offsetX", s.offsetX.toDouble())
        put("offsetY", s.offsetY.toDouble())
    }

    private fun decodeShadow(o: JSONObject?): ShadowSpec {
        if (o == null) return ShadowSpec()
        return ShadowSpec(
            enabled = o.optBoolean("enabled", false),
            colorArgb = parseColorLong(o, "colorArgb", 0xAA000000),
            blurRadius = o.optDouble("blurRadius", 18.0).toFloat(),
            offsetX = o.optDouble("offsetX", 0.0).toFloat(),
            offsetY = o.optDouble("offsetY", 8.0).toFloat()
        )
    }

    private fun encodeShape(s: ShapeSpec): JSONObject = JSONObject().apply {
        put("shapeType", s.shapeType.name)
        put("width", s.width.toDouble())
        put("height", s.height.toDouble())
        put("cornerRadius", s.cornerRadius.toDouble())
        put("points", s.points)
        put("innerRadiusRatio", s.innerRadiusRatio.toDouble())
    }

    private fun decodeShape(o: JSONObject?): ShapeSpec {
        if (o == null) return ShapeSpec()
        return ShapeSpec(
            shapeType = enumOrDefault(o.optString("shapeType"), ShapeType.CIRCLE),
            width = o.optDouble("width", 200.0).toFloat(),
            height = o.optDouble("height", 200.0).toFloat(),
            cornerRadius = o.optDouble("cornerRadius", 24.0).toFloat(),
            points = o.optInt("points", 5),
            innerRadiusRatio = o.optDouble("innerRadiusRatio", 0.48).toFloat()
        )
    }

    private fun encodeText(t: TextSpec): JSONObject = JSONObject().apply {
        put("text", t.text)
        put("fontSizeSp", t.fontSizeSp.toDouble())
        put("letterSpacing", t.letterSpacing.toDouble())
        put("lineHeightMultiplier", t.lineHeightMultiplier.toDouble())
        put("align", t.align)
        put("bold", t.bold)
        put("italic", t.italic)
    }

    private fun decodeText(o: JSONObject?): TextSpec {
        if (o == null) return TextSpec()
        return TextSpec(
            text = o.optString("text", "AI Motion"),
            fontSizeSp = o.optDouble("fontSizeSp", 64.0).toFloat(),
            letterSpacing = o.optDouble("letterSpacing", 0.0).toFloat(),
            lineHeightMultiplier = o.optDouble("lineHeightMultiplier", 1.2).toFloat(),
            align = o.optInt("align", 0),
            bold = o.optBoolean("bold", true),
            italic = o.optBoolean("italic", false)
        )
    }

    private fun decodeVectorPaths(arr: JSONArray?): List<VectorStrokePath> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val ptsArr = o.optJSONArray("points")
            val pts = if (ptsArr != null) {
                (0 until ptsArr.length()).map { j ->
                    val p = ptsArr.getJSONObject(j)
                    VectorPoint(p.optDouble("x", 0.0).toFloat(), p.optDouble("y", 0.0).toFloat())
                }
            } else emptyList()
            VectorStrokePath(
                points = pts,
                colorArgb = parseColorLong(o, "colorArgb", 0xFFE9CC68),
                width = o.optDouble("width", 8.0).toFloat(),
                closed = o.optBoolean("closed", false)
            )
        }
    }

    private fun decodeAudio(o: JSONObject?): AudioSpec {
        if (o == null) return AudioSpec()
        val waveArr = o.optJSONArray("waveformSamples")
        val wave = if (waveArr != null) {
            (0 until waveArr.length()).map { waveArr.optDouble(it, 0.3).toFloat() }
        } else emptyList()
        return AudioSpec(
            volume = o.optDouble("volume", 1.0).toFloat(),
            fadeInMs = o.optLong("fadeInMs", 0L),
            fadeOutMs = o.optLong("fadeOutMs", 0L),
            sourceStartMs = o.optLong("sourceStartMs", 0L),
            muted = o.optBoolean("muted", false),
            waveformSamples = wave
        )
    }

    private fun decodeCamera(o: JSONObject?): CameraSpec {
        if (o == null) return CameraSpec()
        return CameraSpec(
            zoom = o.optDouble("zoom", 1.0).toFloat(),
            focusDistance = o.optDouble("focusDistance", 0.0).toFloat(),
            blurAmount = o.optDouble("blurAmount", 0.0).toFloat(),
            fogAmount = o.optDouble("fogAmount", 0.0).toFloat(),
            fogColorArgb = parseColorLong(o, "fogColorArgb", 0xFF141720)
        )
    }

    private fun encodeEffect(e: EffectInstance): JSONObject = JSONObject().apply {
        put("id", e.id)
        put("effectId", e.effectId)
        put("displayName", e.displayName)
        put("enabled", e.enabled)
        put("params", JSONObject().apply {
            e.params.forEach { (k, v) ->
                val pObj = JSONObject()
                when (v) {
                    is EffectParamValue.FloatVal -> {
                        pObj.put("kind", "float")
                        pObj.put("value", v.value.toDouble())
                    }
                    is EffectParamValue.ColorVal -> {
                        pObj.put("kind", "color")
                        pObj.put("argb", v.argb)
                    }
                    is EffectParamValue.BoolVal -> {
                        pObj.put("kind", "bool")
                        pObj.put("value", v.value)
                    }
                    is EffectParamValue.EnumVal -> {
                        pObj.put("kind", "enum")
                        pObj.put("value", v.value)
                    }
                    is EffectParamValue.PointVal -> {
                        pObj.put("kind", "point")
                        pObj.put("x", v.x.toDouble())
                        pObj.put("y", v.y.toDouble())
                    }
                }
                put(k, pObj)
            }
        })
    }

    private fun decodeEffects(arr: JSONArray?): List<EffectInstance> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val paramsObj = o.optJSONObject("params")
            val params = mutableMapOf<String, EffectParamValue>()
            if (paramsObj != null) {
                val keys = paramsObj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val pObj = paramsObj.optJSONObject(key) ?: continue
                    val value: EffectParamValue = when (pObj.optString("kind")) {
                        "color" -> EffectParamValue.ColorVal(parseColorLong(pObj, "argb", 0xFFFFFFFF))
                        "bool" -> EffectParamValue.BoolVal(pObj.optBoolean("value", false))
                        "enum" -> EffectParamValue.EnumVal(pObj.optString("value", ""))
                        "point" -> EffectParamValue.PointVal(
                            pObj.optDouble("x", 0.5).toFloat(),
                            pObj.optDouble("y", 0.5).toFloat()
                        )
                        else -> EffectParamValue.FloatVal(pObj.optDouble("value", 0.0).toFloat())
                    }
                    params[key] = value
                }
            }
            EffectInstance(
                id = o.getString("id"),
                effectId = o.getString("effectId"),
                displayName = o.optString("displayName", o.getString("effectId")),
                enabled = o.optBoolean("enabled", true),
                params = params
            )
        }
    }

    private fun encodeKeyframe(k: Keyframe): JSONObject = JSONObject().apply {
        put("id", k.id)
        put("propertyKey", k.propertyKey)
        put("timeMs", k.timeMs)
        when (val v = k.value) {
            is KeyframeValue.NumberValue -> {
                put("valueKind", "number")
                put("numberValue", v.value.toDouble())
            }
            is KeyframeValue.ColorValue -> {
                put("valueKind", "color")
                put("colorArgb", v.argb)
            }
        }
        put("easing", JSONObject().apply {
            put("preset", k.easing.preset.name)
            put("x1", k.easing.x1.toDouble())
            put("y1", k.easing.y1.toDouble())
            put("x2", k.easing.x2.toDouble())
            put("y2", k.easing.y2.toDouble())
            put("paramA", k.easing.paramA.toDouble())
            put("paramB", k.easing.paramB.toDouble())
        })
    }

    private fun decodeKeyframes(arr: JSONArray?): List<Keyframe> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val valKind = o.optString("valueKind", "number")
            val kfVal = if (valKind == "color") {
                KeyframeValue.ColorValue(parseColorLong(o, "colorArgb", 0xFFFFFFFF))
            } else {
                KeyframeValue.NumberValue(o.optDouble("numberValue", 0.0).toFloat())
            }
            val eObj = o.optJSONObject("easing")
            val easing = if (eObj != null) {
                EasingSpec(
                    preset = enumOrDefault(eObj.optString("preset"), EasingPreset.EASE_IN_OUT),
                    x1 = eObj.optDouble("x1", 0.42).toFloat(),
                    y1 = eObj.optDouble("y1", 0.0).toFloat(),
                    x2 = eObj.optDouble("x2", 0.58).toFloat(),
                    y2 = eObj.optDouble("y2", 1.0).toFloat(),
                    paramA = eObj.optDouble("paramA", 1.0).toFloat(),
                    paramB = eObj.optDouble("paramB", 4.0).toFloat()
                )
            } else EasingSpec()
            Keyframe(
                id = o.getString("id"),
                propertyKey = o.getString("propertyKey"),
                timeMs = o.optLong("timeMs", 0L),
                value = kfVal,
                easing = easing
            )
        }
    }

    private fun parseColorLong(obj: JSONObject, key: String, fallback: Long): Long {
        if (!obj.has(key)) return fallback
        val raw = obj.opt(key)
        return when (raw) {
            is Number -> raw.toLong()
            is String -> runCatching {
                val clean = raw.removePrefix("#")
                when (clean.length) {
                    6 -> 0xFF000000L or clean.toLong(16)
                    8 -> clean.toLong(16)
                    else -> fallback
                }
            }.getOrDefault(fallback)
            else -> fallback
        }
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(raw: String?, fallback: T): T {
        if (raw.isNullOrBlank()) return fallback
        return runCatching { enumValueOf<T>(raw) }.getOrDefault(fallback)
    }
}
