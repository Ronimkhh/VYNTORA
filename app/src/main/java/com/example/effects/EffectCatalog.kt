package com.example.effects

import com.squareup.moshi.JsonReader
import okio.Buffer

/**
 * Category-wise effect catalog loaded from the bundled `effects_catalog.json` resource.
 *
 * The JSON file holds every effect of the Effects pack grouped by category, including its
 * parameter definitions. Keeping the catalog as data makes it easy to add or refine effects
 * without touching the UI or the renderer.
 */
object EffectCatalog {

    private const val CATALOG_RESOURCE = "effects_catalog.json"

    val all: List<EffectDefinition> by lazy { loadCatalog() }

    private val byIdMap: Map<String, EffectDefinition> by lazy {
        all.associateBy { it.id }
    }

    private val byNameLowerMap: Map<String, EffectDefinition> by lazy {
        all.associateBy { it.name.trim().lowercase() }
    }

    val recommended: List<EffectDefinition> by lazy {
        val priorityIds = listOf(
            "beat_glow", "motion_blur", "gaussian_blur", "glass", "squeeze",
            "beat_flash", "deep_glow", "dark_glow", "liquid_glass", "warm_glow", "pulse_opacity"
        )
        priorityIds.mapNotNull { byIdMap[it] }
    }

    fun byId(idOrName: String): EffectDefinition? {
        val key = idOrName.trim()
        byIdMap[key]?.let { return it }
        return byNameLowerMap[key.lowercase()]
    }

    fun paramsFor(effectId: String): List<EffectParamDef> {
        val def = byId(effectId) ?: return emptyList()
        return if (def.presetUnderlyingId != null) {
            byId(def.presetUnderlyingId)?.params ?: emptyList()
        } else {
            def.params
        }
    }

    fun byCategory(category: EffectCategory): List<EffectDefinition> = when (category) {
        EffectCategory.NEW -> all.filter { it.isNew }
        EffectCategory.AI -> all.filter { it.isAiTag || it.category == EffectCategory.AI }
        else -> all.filter { it.category == category }
    }

    fun search(query: String): List<EffectDefinition> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return all
        return all.filter {
            it.name.lowercase().contains(q) ||
                it.id.lowercase().contains(q) ||
                it.category.title.lowercase().contains(q) ||
                it.description.lowercase().contains(q)
        }
    }

    // ---------------------------------------------------------------------
    // JSON resource loading
    // ---------------------------------------------------------------------

    private fun loadCatalog(): List<EffectDefinition> {
        val json = readCatalogJson()
        val effects = ArrayList<EffectDefinition>(192)
        JsonReader.of(Buffer().writeUtf8(json)).use { reader ->
            reader.beginObject()
            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "categories" -> readCategories(reader, effects)
                    else -> reader.skipValue()
                }
            }
            reader.endObject()
        }
        return effects
    }

    private fun readCatalogJson(): String {
        val loader = EffectCatalog::class.java.classLoader
            ?: Thread.currentThread().contextClassLoader
            ?: ClassLoader.getSystemClassLoader()
        val stream = loader.getResourceAsStream(CATALOG_RESOURCE)
            ?: error("Missing bundled effect catalog resource '$CATALOG_RESOURCE'")
        return stream.use { it.readBytes().toString(Charsets.UTF_8) }
    }

    private fun readCategories(reader: JsonReader, out: MutableList<EffectDefinition>) {
        reader.beginArray()
        while (reader.hasNext()) {
            reader.beginObject()
            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "effects" -> {
                        reader.beginArray()
                        while (reader.hasNext()) {
                            readEffect(reader)?.let { out.add(it) }
                        }
                        reader.endArray()
                    }
                    else -> reader.skipValue()
                }
            }
            reader.endObject()
        }
        reader.endArray()
    }

    private fun readEffect(reader: JsonReader): EffectDefinition? {
        var id = ""
        var name = ""
        var category = EffectCategory.OTHER
        var description = ""
        var isNew = false
        var isRecommended = false
        var isAiTag = false
        var supportLevel = EffectSupportLevel.FULL
        var presetUnderlyingId: String? = null
        val params = ArrayList<EffectParamDef>()
        val presetOverrides = LinkedHashMap<String, com.example.model.EffectParamValue>()

        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "id" -> id = reader.nextString()
                "name" -> name = reader.nextString()
                "category" -> {
                    val raw = reader.nextString()
                    category = EffectCategory.entries.firstOrNull { it.name == raw } ?: EffectCategory.OTHER
                }
                "description" -> description = reader.nextString()
                "isNew" -> isNew = reader.nextBoolean()
                "isRecommended" -> isRecommended = reader.nextBoolean()
                "isAiTag" -> isAiTag = reader.nextBoolean()
                "supportLevel" -> {
                    val raw = reader.nextString()
                    supportLevel = EffectSupportLevel.entries.firstOrNull { it.name == raw } ?: EffectSupportLevel.FULL
                }
                "presetUnderlyingId" -> presetUnderlyingId = if (reader.peek() == JsonReader.Token.NULL) {
                    reader.skipValue()
                    null
                } else {
                    reader.nextString()
                }
                "params" -> {
                    reader.beginArray()
                    while (reader.hasNext()) {
                        readParam(reader)?.let { params.add(it) }
                    }
                    reader.endArray()
                }
                "presetOverrides" -> reader.skipValue()
                else -> reader.skipValue()
            }
        }
        reader.endObject()

        if (id.isBlank()) return null
        return EffectDefinition(
            id = id,
            name = name.ifBlank { id },
            category = category,
            description = description,
            params = params,
            isNew = isNew,
            isRecommended = isRecommended,
            isAiTag = isAiTag,
            supportLevel = supportLevel,
            presetUnderlyingId = presetUnderlyingId,
            presetOverrides = presetOverrides
        )
    }

    private fun readParam(reader: JsonReader): EffectParamDef? {
        var type = ""
        var id = ""
        var label = ""
        var unit = ""
        var min = 0f
        var max = 1f
        var defaultFloat = 0f
        var defaultArgb = 0xFFFFFFFFL
        var defaultBool = false
        var options: List<String> = emptyList()
        var defaultString = ""
        var defaultX = 0.5f
        var defaultY = 0.5f

        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "type" -> type = reader.nextString()
                "id" -> id = reader.nextString()
                "label" -> label = reader.nextString()
                "unit" -> unit = reader.nextString()
                "min" -> min = reader.nextDouble().toFloat()
                "max" -> max = reader.nextDouble().toFloat()
                "default" -> when (type) {
                    "bool" -> defaultBool = reader.nextBoolean()
                    "enum" -> defaultString = reader.nextString()
                    else -> defaultFloat = reader.nextDouble().toFloat()
                }
                "defaultArgb" -> defaultArgb = reader.nextDouble().toLong()
                "options" -> {
                    val list = ArrayList<String>(4)
                    reader.beginArray()
                    while (reader.hasNext()) list.add(reader.nextString())
                    reader.endArray()
                    options = list
                }
                "defaultX" -> defaultX = reader.nextDouble().toFloat()
                "defaultY" -> defaultY = reader.nextDouble().toFloat()
                else -> reader.skipValue()
            }
        }
        reader.endObject()

        if (id.isBlank()) return null
        return when (type) {
            "float" -> EffectParamDef.FloatParam(
                id = id,
                label = label.ifBlank { id },
                min = min,
                max = max,
                default = defaultFloat,
                unit = unit
            )
            "color" -> EffectParamDef.ColorParam(
                id = id,
                label = label.ifBlank { id },
                defaultArgb = defaultArgb,
                unit = unit.ifBlank { "hex" }
            )
            "bool" -> EffectParamDef.BoolParam(
                id = id,
                label = label.ifBlank { id },
                default = defaultBool,
                unit = unit
            )
            "enum" -> EffectParamDef.EnumParam(
                id = id,
                label = label.ifBlank { id },
                options = options,
                default = defaultString.ifBlank { options.firstOrNull() ?: "" },
                unit = unit
            )
            "point" -> EffectParamDef.PointParam(
                id = id,
                label = label.ifBlank { id },
                defaultX = defaultX,
                defaultY = defaultY,
                unit = unit.ifBlank { "uv" }
            )
            else -> null
        }
    }
}
