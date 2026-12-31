package com.example.engine.effects

import android.graphics.Bitmap
import android.graphics.Typeface
import com.example.effects.EffectCatalog
import com.example.effects.EffectParamDef
import com.example.model.EffectParamValue

/**
 * Dispatcher for the effects pack (177 effects extracted from the Effects/ catalog).
 *
 * Parameter values from the editor are converted into the plain maps expected by the
 * generated kernels:
 *  - FloatParam  -> p[id]
 *  - EnumParam   -> p[id] = ordinal index of the selected option
 *  - PointParam  -> p[id + "_x"], p[id + "_y"]
 *  - ColorParam  -> c[id] = ARGB int
 *  - BoolParam   -> b[id]
 */
internal object EffectsPackEngine {

    val textEffectIds: Set<String> = setOf(
        "text_progress",
        "text_transform",
        "text_randomizer",
        "text_shake",
        "font_weight",
        "text_spacing",
        "text_blips",
        "count_up_down",
        "timecode",
        "text_along_path"
    )

    fun isTextEffect(effectId: String): Boolean = effectId in textEffectIds

    private class ParamMaps(
        val p: Map<String, Float>,
        val c: Map<String, Int>,
        val b: Map<String, Boolean>
    )

    private fun buildMaps(effectId: String, params: Map<String, EffectParamValue>): ParamMaps {
        val p = HashMap<String, Float>(params.size * 2 + 4)
        val c = HashMap<String, Int>(8)
        val b = HashMap<String, Boolean>(8)
        val defs = EffectCatalog.byId(effectId)?.params
        for ((key, value) in params) {
            when (value) {
                is EffectParamValue.FloatVal -> {
                    if (value.value.isFinite()) p[key] = value.value
                }
                is EffectParamValue.ColorVal -> c[key] = value.argb.toInt()
                is EffectParamValue.BoolVal -> b[key] = value.value
                is EffectParamValue.EnumVal -> {
                    val enumDef = defs?.firstOrNull { it.id == key } as? EffectParamDef.EnumParam
                    val index = if (enumDef != null) {
                        val current = enumDef.options.indexOf(value.value)
                        if (current >= 0) current else enumDef.options.indexOf(enumDef.default).coerceAtLeast(0)
                    } else {
                        0
                    }
                    p[key] = index.toFloat()
                }
                is EffectParamValue.PointVal -> {
                    if (value.x.isFinite()) p[key + "_x"] = value.x
                    if (value.y.isFinite()) p[key + "_y"] = value.y
                }
            }
        }
        return ParamMaps(p, c, b)
    }

    /** Applies a pack effect to a bitmap. Returns null when [effectId] is not part of the pack. */
    fun apply(
        effectId: String,
        src: Bitmap,
        params: Map<String, EffectParamValue>,
        timeMs: Long,
        beatTimes: List<Long>
    ): Bitmap? {
        if (src.isRecycled || src.width <= 0 || src.height <= 0) return null
        val maps = buildMaps(effectId, params)
        val p = maps.p
        val c = maps.c
        val b = maps.b
        return when (effectId) {
            "blur" -> BlurEffect.apply(src, p, c)
            "box_blur" -> BoxBlurEffect.apply(src, p, c)
            "gaussian_blur" -> GaussianBlurEffect.apply(src, p, c)
            "inner_blur" -> InnerBlurEffect.apply(src, p, c)
            "directional_blur" -> DirectionalBlurEffect.apply(src, p, c)
            "motion_blur" -> MotionBlurEffect.apply(src, p, c)
            "smear" -> SmearEffect.apply(src, p, c)
            "warp_blur" -> WarpBlurEffect.apply(src, p, c)
            "zoom_blur" -> ZoomBlurEffect.apply(src, p, c)
            "chromatic_zoom_blur" -> ChromaticZoomBlurEffect.apply(src, p, c)
            "zoom_streaks" -> ZoomStreaksEffect.apply(src, p, c)
            "spin_streaks" -> SpinStreaksEffect.apply(src, p, c)
            "linear_streaks" -> LinearStreaksEffect.apply(src, p, c)
            "streak_strips" -> StreakStripsEffect.apply(src, p, c)
            "spin_blur" -> SpinBlurEffect.apply(src, p, c)
            "vortex_blur" -> VortexBlurEffect.apply(src, p, c)
            "lens_blur" -> LensBlurEffect.apply(src, p, c)
            "mask_blur" -> MaskBlurEffect.apply(src, p, c)
            "mosaic" -> MosaicEffect.apply(src, p, c)
            "sharpen" -> SharpenEffect.apply(src, p, c)
            "unsharp_mask" -> UnsharpMaskEffect.apply(src, p, c)
            "denoise" -> DenoiseEffect.apply(src, p, c)
            "true_motion_blur" -> TrueMotionBlurEffect.apply(src, p, c)
            "beat_blur" -> BeatBlurEffect.apply(src, p, c)
            "beat_flash" -> BeatFlashEffect.apply(src, p, c, timeMs, beatTimes)
            "beat_glow" -> BeatGlowEffect.apply(src, p, c, timeMs, beatTimes)
            "brightness_contrast" -> BrightnessContrastEffect.apply(src, p)
            "bump_map" -> BumpMapEffect.apply(src, p, b)
            "bump_map_2" -> BumpMap2Effect.apply(src, p, b)
            "channel_mixer" -> ChannelMixerEffect.apply(src, p, b)
            "color_adjust" -> ColorAdjustEffect.apply(src, p)
            "color_balance" -> ColorBalanceEffect.apply(src, p, b)
            "color_temperature" -> ColorTemperatureEffect.apply(src, p, b)
            "color_tune" -> ColorTuneEffect.apply(src, p, b)
            "colorize" -> ColorizeEffect.apply(src, p)
            "dark_glow" -> DarkGlowEffect.apply(src, p)
            "deep_glow" -> DeepGlowEffect.apply(src, p, c)
            "drop_shadow" -> DropShadowEffect.apply(src, p, c, b)
            "exposure_gamma" -> ExposureGammaEffect.apply(src, p)
            "four_color_gradient" -> FourColorGradientEffect.apply(src, p, c)
            "gradient_overlay" -> GradientOverlayEffect.apply(src, p, c, b)
            "hsl" -> HSLEffect.apply(src, p)
            "highlights_shadows" -> HighlightsAndShadowsEffect.apply(src, p, b)
            "hue_saturation" -> HueAndSaturationEffect.apply(src, p)
            "hue_shift" -> HueShiftEffect.apply(src, p)
            "invert" -> InvertEffect.apply(src, p, b)
            "light_glow" -> LightGlowEffect.apply(src, p, c)
            "long_shadow" -> LongShadowEffect.apply(src, p, c, b)
            "posterize_advanced" -> PosterizeAdvancedEffect.apply(src, p, b)
            "radial_shadow" -> RadialShadowEffect.apply(src, p, c, b)
            "rays" -> RaysEffect.apply(src, p, c, b)
            "replace_color" -> ReplaceColorEffect.apply(src, p, c, b)
            "rgb_split" -> RGBSplitEffect.apply(src, p)
            "saturation_vibrance" -> SaturationVibranceEffect.apply(src, p)
            "sepia" -> SepiaEffect.apply(src, p)
            "soft_glow" -> SoftGlowEffect.apply(src, p)
            "solid_color" -> SolidColorEffect.apply(src, p, c)
            "spot_color" -> SpotColorEffect.apply(src, p, c, b)
            "threshold" -> ThresholdEffect.apply(src, p, c, b)
            "tint" -> TintEffect.apply(src, p, c, b)
            "swirl" -> SwirlEffect.apply(src, p, c)
            "pinch_bulge" -> PinchBulgeEffect.apply(src, p, c)
            "puppet_pin" -> PuppetPinEffect.apply(src, p, c)
            "inner_pinch_bulge" -> InnerPinchBulgeEffect.apply(src, p, c)
            "glitch" -> GlitchEffect.apply(src, p, c)
            "noise_displace" -> NoiseDisplaceEffect.apply(src, p, c)
            "ripple" -> RippleEffect.apply(src, p, c)
            "circular_ripple" -> CircularRippleEffect.apply(src, p, c)
            "wave_warp" -> WaveWarpEffect.apply(src, p, c)
            "turbulent_displace" -> TurbulentDisplaceEffect.apply(src, p, c)
            "fractal_warp" -> FractalWarpEffect.apply(src, p, c)
            "tiles" -> TilesEffect.apply(src, p, c)
            "hexagon_tiling" -> HexagonTilingEffect.apply(src, p, c)
            "tile_rotate" -> TileRotateEffect.apply(src, p, c)
            "tile_shift" -> TileShiftEffect.apply(src, p, c)
            "hexagon_tile_rotate" -> HexagonTileRotateEffect.apply(src, p, c)
            "hexagon_tile_shift" -> HexagonTileShiftEffect.apply(src, p, c)
            "squeeze" -> SqueezeEffect.apply(src, p, c)
            "polar_coordinates" -> PolarCoordinatesEffect.apply(src, p, c)
            "viewer_360" -> Viewer360Effect.apply(src, p, c)
            "reorient_sphere_360" -> ReorientSphere360Effect.apply(src, p, c)
            "stretch_segment" -> StretchSegmentEffect.apply(src, p, c)
            "bend" -> BendEffect.apply(src, p, c)
            "curl" -> CurlEffect.apply(src, p, c)
            "glass" -> GlassEffect.apply(src, p, c)
            "broken_glass" -> BrokenGlassEffect.apply(src, p, c)
            "displacement_map" -> DisplacementMapEffect.apply(src, p, c)
            "polar_displacement_map" -> PolarDisplacementMapEffect.apply(src, p, c)
            "omino_glass" -> OminoGlassEffect.apply(src, p, c)
            "liquid_glass" -> LiquidGlassEffect.apply(src, p, c)
            "pixelate" -> PixelateEffect.apply(src, p, c)
            "kaleidoscope" -> KaleidoscopeEffect.apply(src, p, c)
            "mirror" -> MirrorEffect.apply(src, p, c)
            "beat_glitch" -> BeatGlitchEffect.apply(src, p, c)
            "vhs" -> VhsEffect.apply(src, p, c)
            "datamosh" -> DatamoshEffect.apply(src, p, c)
            "vignette" -> VignetteEffect.apply(src, p, c)
            "chroma_key" -> ChromaKeyEffect.apply(src, p, c)
            "advanced_chroma_key" -> AdvancedChromaKeyEffect.apply(src, p, c)
            "key_spill_cleaner" -> KeySpillCleanerEffect.apply(src, p, c)
            "luma_key" -> LumaKeyEffect.apply(src, p, c)
            "difference_matte" -> DifferenceMatteEffect.apply(src, p, c)
            "luma_stamper" -> LumaStamperEffect.apply(src, p, c)
            "solid_matte" -> SolidMatteEffect.apply(src, p, c)
            "crop" -> CropEffect.apply(src, p, c)
            "wipe" -> WipeEffect.apply(src, p, c)
            "radial_wipe" -> RadialWipeEffect.apply(src, p, c)
            "matte_choker" -> MatteChokerEffect.apply(src, p, c)
            "matte_fringe" -> MatteFringeEffect.apply(src, p, c)
            "dissolve" -> DissolveEffect.apply(src, p, c)
            "block_dissolve" -> BlockDissolveEffect.apply(src, p, c)
            "blink" -> BlinkEffect.apply(src, p, c)
            "fade_in_out" -> FadeInOutEffect.apply(src, p, c)
            "feather" -> FeatherEffect.apply(src, p, c)
            "flicker" -> FlickerEffect.apply(src, p, c)
            "pulse_opacity" -> PulseOpacityEffect.apply(src, p, c)
            "omino_diffusion" -> OminoDiffusionEffect.apply(src, p, c)
            "hexagon_array" -> HexagonArrayEffect.apply(src, p, c)
            "contour_strips" -> ContourStripsEffect.apply(src, p, c)
            "ribbon" -> RibbonEffect.apply(src, p, c)
            "lens_flare" -> LensFlareEffect.apply(src, p, c)
            "scanlines" -> ScanlinesEffect.apply(src, p, c)
            "stripes" -> StripesEffect.apply(src, p, c)
            "voronoi_cells" -> VoronoiCellsEffect.apply(src, p, c)
            "star" -> StarEffect.apply(src, p, c)
            "checker" -> CheckerEffect.apply(src, p, c)
            "grid" -> GridEffect.apply(src, p, c)
            "dots" -> DotsEffect.apply(src, p, c)
            "radial_rays" -> RadialRaysEffect.apply(src, p, c)
            "lightning" -> LightningEffect.apply(src, p, c)
            "energy_beam" -> EnergyBeamEffect.apply(src, p, c)
            "iridescence" -> IridescenceEffect.apply(src, p, c)
            "starfield" -> StarfieldEffect.apply(src, p, c)
            "simple_starfield" -> SimpleStarfieldEffect.apply(src, p, c)
            "particles" -> ParticlesEffect.apply(src, p, c)
            "film_grain" -> FilmGrainEffect.apply(src, p, c)
            "grunge" -> GrungeEffect.apply(src, p, c)
            "turbulence" -> TurbulenceEffect.apply(src, p, c)
            "clouds" -> CloudsEffect.apply(src, p, c)
            "fractal_ridges" -> FractalRidgesEffect.apply(src, p, c)
            "block_noise" -> BlockNoiseEffect.apply(src, p, c)
            "noise" -> NoiseEffect.apply(src, p, c)
            "static" -> StaticEffect.apply(src, p, c)
            "tile" -> TileEffect.apply(src, p, c)
            "repeat" -> RepeatEffect.apply(src, p, c)
            "video_feedback" -> VideoFeedbackEffect.apply(src, p, c)
            "linear_repeat" -> LinearRepeatEffect.apply(src, p, c)
            "radial_repeat" -> RadialRepeatEffect.apply(src, p, c)
            "scatter_repeat" -> ScatterRepeatEffect.apply(src, p, c)
            "grid_repeat" -> GridRepeatEffect.apply(src, p, c)
            "repeat_along_path" -> RepeatAlongPathEffect.apply(src, p, c)
            "scatter_field" -> ScatterFieldEffect.apply(src, p, c)
            "text_progress" -> TextProgressEffect.apply(src, p, c)
            "text_transform" -> TextTransformEffect.apply(src, p, c)
            "text_randomizer" -> TextRandomizerEffect.apply(src, p, c)
            "text_shake" -> TextShakeEffect.apply(src, p, c)
            "font_weight" -> FontWeightEffect.apply(src, p, c)
            "text_spacing" -> TextSpacingEffect.apply(src, p, c)
            "text_blips" -> TextBlipsEffect.apply(src, p, c)
            "count_up_down" -> CountUpDownEffect.apply(src, p, c)
            "timecode" -> TimecodeEffect.apply(src, p, c)
            "text_along_path" -> TextAlongPathEffect.apply(src, p, c)
            "cartoon" -> CartoonEffect.apply(src, p, c)
            "outline" -> OutlineEffect.apply(src, p, c)
            "contour_lines" -> ContourLinesEffect.apply(src, p, c)
            "contour_gradient" -> ContourGradientEffect.apply(src, p, c, b)
            "emboss" -> EmbossEffect.apply(src, p, b)
            "roughen_edges" -> RoughenEdgesEffect.apply(src, p, c)
            "halftone_dots" -> HalftoneDotsEffect.apply(src, p, c, b)
            "halftone_lines" -> HalftoneLinesEffect.apply(src, p, c)
            "cmyk_halftone_dots" -> CmykHalftoneDotsEffect.apply(src, p, c)
            "ascii" -> AsciiEffect.apply(src, p, c, b)
            "pixel_tiles" -> PixelTilesEffect.apply(src, p, c, b, timeMs)
            "stroke_taper" -> StrokeTaperEffect.apply(src, p)
            "stroke_color" -> StrokeColorEffect.apply(src, p, c)
            "light_sweep" -> LightSweepEffect.apply(src, p, c, timeMs)
            "warm_glow" -> WarmGlowEffect.apply(src, p, c, b)
            else -> null
        }
    }

    /**
     * Renders a text effect using the real text of a TEXT layer instead of the pack's
     * placeholder string. Returns null when [effectId] is not a text effect.
     */
    fun renderTextEffect(
        effectId: String,
        text: String,
        width: Int,
        height: Int,
        params: Map<String, EffectParamValue>,
        fallbackColorArgb: Int?,
        typeface: Typeface?
    ): Bitmap? {
        if (effectId !in textEffectIds) return null
        val w = width.coerceAtLeast(1)
        val h = height.coerceAtLeast(1)
        val maps = buildMaps(effectId, params)
        val p = maps.p
        val c = maps.c.toMutableMap()
        if (fallbackColorArgb != null) {
            val def = EffectCatalog.byId(effectId)
            val colorDef = def?.params?.firstOrNull { it.id == "color" } as? EffectParamDef.ColorParam
            if (c["color"] == null || (colorDef != null && c["color"] == colorDef.defaultArgb.toInt())) {
                c["color"] = fallbackColorArgb
            }
        }
        return when (effectId) {
            "text_progress" -> TextProgressEffect.renderText(text, w, h, p, c, typeface)
            "text_transform" -> TextTransformEffect.renderText(text, w, h, p, c, typeface)
            "text_randomizer" -> TextRandomizerEffect.renderText(text, w, h, p, c, typeface)
            "text_shake" -> TextShakeEffect.renderText(text, w, h, p, c, typeface)
            "font_weight" -> FontWeightEffect.renderText(text, w, h, p, c, typeface)
            "text_spacing" -> TextSpacingEffect.renderText(text, w, h, p, c, typeface)
            "text_blips" -> TextBlipsEffect.renderText(text, w, h, p, c, typeface)
            "count_up_down" -> CountUpDownEffect.renderText("", "", w, h, p, c, typeface)
            "timecode" -> TimecodeEffect.renderTimecode(w, h, p, c, typeface)
            "text_along_path" -> TextAlongPathEffect.renderText(text, w, h, p, c, typeface)
            else -> null
        }
    }
}
