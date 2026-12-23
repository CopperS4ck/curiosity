package io.github.vanillaideas.client;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Compile-time GLSL patcher for Blood Moon / Azure Moon support across Iris shaderpacks.
 * Operates on JCPP-preprocessed, include-inlined GLSL using pure branchless expressions
 * driven by precomputed UBO uniforms so patches are valid both at global scope and inside
 * functions, with zero runtime shader recompilation and near-zero GPU cost.
 */
public final class IrisMoonShaderPatcher {
    private static final String[] MOON_UNIFORMS = {
        "curiosityMoonParams",
        "curiosityMoonLight",
        "curiosityMoonWater",
        "curiosityFogParams"
    };

    private static final Pattern VERSION_LINE = Pattern.compile("(?m)^[ \\t]*#version\\b[^\\r\\n]*\\r?\\n?");
    private static final Pattern HEADER_LINE = Pattern.compile(
        "^(?:[ \\t]*#(?:version|extension|pragma)|[ \\t]*precision\\b|[ \\t]*//|/\\*[^\\n]*\\*/).*$"
    );
    private static final Pattern BLOCK_COMMENT = Pattern.compile("/\\*[\\s\\S]*?\\*/");
    private static final Pattern OUT_VEC = Pattern.compile(
        "(?m)^[ \\t]*(?:layout\\s*\\([^)]*location\\s*=\\s*0[^)]*\\)\\s*)?out\\s+(vec[34])\\s+(\\w+)\\s*;"
    );
    private static final Pattern MAIN_DECL = Pattern.compile("(?m)\\bvoid\\s+main\\s*\\(\\s*(?:void)?\\s*\\)");

    // Photon native hooks (matched against JCPP-expanded GLSL!)
    private static final Pattern PHOTON_MOON_TINT_RETURN = Pattern.compile(
        "(vec3\\s+get_moon_tint\\s*\\(\\s*\\)\\s*\\{[\\s\\S]{0,600}?)return\\s+base_tint\\s*;"
    );
    private static final Pattern PHOTON_MOON_EXPOSURE_RETURN = Pattern.compile(
        "(float\\s+get_moon_exposure\\s*\\(\\s*\\)\\s*\\{[\\s\\S]{0,600}?)(return\\s+base_scale\\s*\\*\\s*moon_phase_brightness\\s*\\*\\s*time_boost)\\s*;"
    );
    private static final Pattern PHOTON_DRAW_MOON_COLORS = Pattern.compile(
        "(vec4\\s+draw_moon\\s*\\(\\s*vec3\\s+\\w+\\s*\\)\\s*\\{[\\s\\S]{0,500}?)"
            + "const\\s+vec3\\s+lit_color\\s*(=[\\s\\S]{0,200}?;)\\s*"
            + "const\\s+vec3\\s+glow_color\\s*(=[\\s\\S]{0,200}?;)"
    );
    private static final Pattern PHOTON_BIOME_WATER_RETURN = Pattern.compile(
        "(vec3\\s+biome_water_coeff\\s*\\(\\s*vec3\\s+\\w+\\s*\\)\\s*\\{[\\s\\S]{0,900}?)"
            + "return\\s+(max0?\\s*\\([\\s\\S]{0,260}?\\)|base_absorption_coeff)\\s*;"
    );
    private static final Pattern PHOTON_WATER_FOG_SIMPLE_SCATTER = Pattern.compile(
        "(mat2x3\\s+water_fog_simple\\s*\\([\\s\\S]{0,500}?)"
            + "(vec3\\s+scattering_coeff\\s*=\\s*vec3\\s*\\([^)]+\\)\\s*;)"
    );
    private static final Pattern PHOTON_WATER_FOG_SIMPLE_RETURN = Pattern.compile(
        "(scattering\\s*\\*=\\s*1\\.0\\s*\\+\\s*multiple_scattering_energy\\s*;[\\s\\S]{0,160}?)(return\\s+mat2x3\\s*\\(\\s*scattering\\s*,\\s*transmittance\\s*\\)\\s*;)"
    );
    private static final Pattern PHOTON_WATER_FOG_VL = Pattern.compile(
        "(mat2x3\\s+raymarch_water_fog\\s*\\([\\s\\S]{0,900}?)"
            + "const\\s+(vec3\\s+absorption_coeff\\s*=[\\s\\S]{0,260}?;)\\s*"
            + "const\\s+(vec3\\s+scattering_coeff\\s*=[\\s\\S]{0,120}?;)\\s*"
            + "const\\s+(vec3\\s+extinction_coeff\\s*=\\s*absorption_coeff\\s*\\+\\s*scattering_coeff\\s*;)"
    );
    private static final Pattern PHOTON_WATER_FOG_VL_RETURN = Pattern.compile(
        "(mat2x3\\s+raymarch_water_fog\\s*\\([\\s\\S]{0,8500}?)(return\\s+mat2x3\\s*\\(\\s*scattering\\s*,\\s*transmittance\\s*\\)\\s*;)"
    );
    private static final Pattern PHOTON_SKY_ATMOSPHERE = Pattern.compile(
        "(\\bsky\\s*\\+=\\s*atmosphere\\s*;)"
    );
    private static final Pattern PHOTON_OVERWORLD_FOG_RETURN = Pattern.compile(
        "(OverworldFogParameters\\s+get_fog_parameters\\s*\\([\\s\\S]{0,4500}?)(return\\s+params\\s*;)"
    );
    private static final Pattern PHOTON_MODDED_LIGHT_MATERIAL = Pattern.compile(
        "(if\\s*\\(\\s*64u\\s*<=\\s*material_mask\\s*&&\\s*material_mask\\s*<\\s*80u\\s*\\)\\s*\\{)"
    );

    // Complementary Reimagined / Unbound hooks (pure initializer expressions, safe at global scope!)
    private static final Pattern COMP_CLEAR_LIGHT = Pattern.compile(
        "(vec3\\s+clearLightColor\\s*=\\s*mix\\s*\\(\\s*)nightClearLightColor\\b"
    );
    private static final Pattern COMP_CLEAR_AMBIENT = Pattern.compile(
        "(vec3\\s+clearAmbientColor\\s*=\\s*mix\\s*\\(\\s*)nightClearAmbientColor\\b"
    );
    private static final Pattern COMP_RAIN_LIGHT = Pattern.compile(
        "(vec3\\s+rainLightColor\\s*=\\s*mix\\s*\\(\\s*)nightRainLightColor\\b"
    );
    private static final Pattern COMP_RAIN_AMBIENT = Pattern.compile(
        "(vec3\\s+rainAmbientColor\\s*=\\s*mix\\s*\\(\\s*)nightRainAmbientColor\\b"
    );
    private static final Pattern COMP_WATER_FOG_COLOR = Pattern.compile(
        "(vec3\\s+waterFogColor\\s*=\\s*)([^;]+);"
    );
    private static final Pattern COMP_WATER_COLOR_MUL = Pattern.compile(
        "(color\\.rgb\\s*=\\s*(?:colorPM|0\\.375)\\s*\\*\\s*)glColorM\\s*;"
    );
    private static final Pattern COMP_ATM_FOG_MUL = Pattern.compile(
        "(fog\\s*\\*=\\s*altitudeFactor\\s*;\\s*)(if\\s*\\(\\s*fog\\s*>\\s*0\\.005)"
    );

    // Bliss (Chocapic13 edit) native hooks (matched against JCPP-expanded GLSL!)
    private static final Pattern BLISS_MOON_COLOR_ASSIGN = Pattern.compile(
        "(\\bmoonColor\\s*=\\s*[^;]+/\\s*4000\\.0\\s*;)"
    );
    private static final Pattern BLISS_ATMOSPHERE_RETURN = Pattern.compile(
        "(vec3\\s+scattering\\s*=\\s*scatteringSun\\s*\\*[^;]+;\\s*)(return\\s+scattering\\s*;)"
    );
    private static final Pattern BLISS_WATER_EPSILON = Pattern.compile(
        "(vec3\\s+waterEpsilon\\s*=\\s*)(vec3\\s*\\([^)]+\\))\\s*;"
    );
    private static final Pattern BLISS_WATER_BG_REFLECT = Pattern.compile(
        "(BackgroundReflection\\.rgb\\s*=\\s*exp\\s*\\(\\s*-8\\.0\\s*\\*\\s*)(vec3\\s*\\([^)]+\\))"
    );
    private static final Pattern BLISS_WATER_COLOR_SCATTER = Pattern.compile(
        "(vec3\\s+scatterCoef\\s*=\\s*[^;]+;)"
    );
    private static final Pattern BLISS_CLOUD_VOL_RETURN = Pattern.compile(
        "(float\\s+cloudVol\\s*\\([\\s\\S]{0,2200}?)(return\\s+uniformFog\\s*\\+\\s*medium_gradientFog\\s*\\+\\s*cloudyFog\\s*\\+\\s*rainyFog\\s*;)"
    );

    // Additional shaderpacks native fog hooks (Solas, VanillaPlus, MakeUp/E-LITE, I Like Vanilla)
    private static final Pattern SOLAS_NORMAL_FOG_CLAMP = Pattern.compile(
        "(float\\s+fog\\s*=\\s*1\\.0\\s*-\\s*exp\\s*\\(\\s*-0\\.005\\s*\\*\\s*lViewPos\\s*\\*\\s*distanceMult\\s*\\)\\s*;\\s*fog\\s*=\\s*clamp\\s*\\(\\s*fog\\s*\\*\\s*density\\s*,\\s*0\\.0\\s*,\\s*1\\.0\\s*\\)\\s*;)"
    );
    private static final Pattern VANILLAPLUS_GET_FOG = Pattern.compile(
        "(vec3\\s+getFog\\s*\\(\\s*vec3\\s+color\\s*,\\s*float\\s+dist\\s*,\\s*vec3\\s+skyColor\\s*,\\s*vec3\\s+sceneDir\\s*\\)\\s*\\{)([\\s\\S]{0,600}?)(color\\s*=\\s*mix\\s*\\(\\s*color\\s*,\\s*skyColor\\s*,\\s*saturate\\s*\\(\\s*alpha\\s*\\)\\s*\\)\\s*;)"
    );
    private static final Pattern MAKEUP_FROG_ADJUST = Pattern.compile(
        "(frogAdjust\\s*=\\s*pow\\s*\\(\\s*clamp\\s*\\(\\s*gl_FogFragCoord\\s*/[\\s\\S]{0,240}?\\)\\s*;)"
    );
    private static final Pattern ILV_BORDER_FOG_RETURN = Pattern.compile(
        "(float\\s+getBorderFogAmount\\s*\\(\\s*vec3\\s+playerPos\\s*,\\s*out\\s+float\\s+fogDistance\\s*\\)\\s*\\{[\\s\\S]{0,1600}?)(return\\s+fogAmount\\s*;)"
    );

    private IrisMoonShaderPatcher() {}

    public static String patchSource(String programName, String source, boolean fragment) {
        if (source == null || source.isEmpty() || source.contains("curiosityMoonParams")) {
            return source;
        }

        String patched = source;
        boolean changed = false;

        // 1. Photon native branchless lighting, moon sphere, sky & water hooks
        String photonPatched = patchPhoton(patched, fragment);
        if (!photonPatched.equals(patched)) {
            patched = photonPatched;
            changed = true;
        }

        // 1b. Photon Curiosity LPV lights opening/flame-only emission (no moon uniforms required)
        boolean materialChanged = false;
        if (fragment && patched.contains("material_mask") && patched.contains("albedo_srgb")) {
            Matcher pm = PHOTON_MODDED_LIGHT_MATERIAL.matcher(patched);
            if (pm.find()) {
                String lightPatch = "if (material_mask == 69u) { "
                    + "float scarletGlow = max(step(0.50, hsl.z), step(0.22, albedo_srgb.r - albedo_srgb.g)); "
                    + "material.emission = 0.78 * albedo_sqrt * scarletGlow; "
                    + "} else if (material_mask == 70u) { "
                    + "material.emission = 0.85 * albedo_sqrt * step(0.48, hsl.y) * step(0.18, albedo_srgb.r - albedo_srgb.b); "
                    + "} else if (material_mask == 75u) { "
                    + "material.emission = 0.80 * albedo_sqrt * step(0.45, hsl.y) * step(0.12, albedo_srgb.b - albedo_srgb.r); "
                    + "} else if (material_mask == 77u) { "
                    + "float dragonGlow = max(step(0.52, hsl.z), step(0.06, min(albedo_srgb.r, albedo_srgb.b) - albedo_srgb.g)); "
                    + "material.emission = 0.82 * albedo_sqrt * dragonGlow; "
                    + "} else if (material_mask == 79u) { "
                    + "material.emission = 0.85 * albedo_sqrt * step(0.08, albedo_srgb.r - albedo_srgb.b); "
                    + "} else " + pm.group(1);
                patched = pm.replaceFirst(Matcher.quoteReplacement(lightPatch));
                materialChanged = true;
            }
        }

        // 2. Complementary Reimagined / Unbound pure-expression hooks (valid at global scope!)
        String compPatched = patchComplementary(patched);
        if (!compPatched.equals(patched)) {
            patched = compPatched;
            changed = true;
        }

        // 3. Bliss native hooks (moonColor, ROBOBO_sky scattering, waterEpsilon & reflections)
        String blissPatched = patchBliss(patched);
        if (!blissPatched.equals(patched)) {
            patched = blissPatched;
            changed = true;
        }

        // 3b. Additional shaderpacks native fog hooks (Solas, VanillaPlus, MakeUp/E-LITE, I Like Vanilla)
        String extraFogPatched = patchOtherPackFog(patched);
        if (!extraFogPatched.equals(patched)) {
            patched = extraFogPatched;
            changed = true;
        }

        // 4. Universal safe fallback grade for final pass of other shaderpacks (Solas, etc.)
        if (!changed && !materialChanged && fragment && isFinalProgram(programName) && !isKnownNativePack(source)) {
            String fallbackPatched = patchFallbackFinal(patched);
            if (!fallbackPatched.equals(patched)) {
                patched = fallbackPatched;
                changed = true;
            }
        }

        return changed ? insertUniformDeclarations(patched) : (materialChanged ? patched : source);
    }

    private static boolean isFinalProgram(String programName) {
        return programName != null && (programName.equals("final") || programName.endsWith("/final"));
    }

    private static boolean isKnownNativePack(String source) {
        return source.contains("Photon Shader")
            || source.contains("cas_filter(")
            || source.contains("display_eotf(")
            || source.contains("DoCompTonemap")
            || source.contains("SharpenImage(")
            || source.contains("doCameraGridLines");
    }

    private static String detectPhotonColorMatrix(String source) {
        if (source.contains("rec709_to_rec2020")) {
            return "rec709_to_rec2020";
        }
        if (source.contains("rec709_to_working_color")) {
            return "rec709_to_working_color";
        }
        if (source.contains("rec709_to_rec709")) {
            return "rec709_to_rec709";
        }
        return null;
    }

    private static String patchPhoton(String source, boolean fragment) {
        String s = source;
        String workMat = detectPhotonColorMatrix(s);

        if (workMat != null) {
            s = replaceFirst(s, PHOTON_MOON_TINT_RETURN,
                "$1return mix(base_tint, pow(curiosityMoonLight.rgb, vec3(2.2)) * " + workMat + ", curiosityMoonParams.x);");
        } else if (s.contains("from_srgb(")) {
            s = replaceFirst(s, PHOTON_MOON_TINT_RETURN,
                "$1return mix(base_tint, from_srgb(curiosityMoonLight.rgb), curiosityMoonParams.x);");
        }

        s = replaceFirst(s, PHOTON_MOON_EXPOSURE_RETURN,
            "$1$2 * curiosityMoonLight.w;");

        s = replaceFirst(s, PHOTON_DRAW_MOON_COLORS,
            "$1vec3 lit_color$2\n"
                + "    vec3 glow_color$3\n"
                + "    lit_color = mix(lit_color, curiosityMoonLight.rgb, curiosityMoonParams.z * 0.95);\n"
                + "    glow_color = mix(glow_color, curiosityMoonLight.rgb * 0.78, curiosityMoonParams.z * 0.95);");

        if (workMat != null) {
            if (fragment && s.contains("atmosphere_transmittance(") && s.contains("sun_dir")
                    && s.contains("ray_dir")) {
                s = replaceFirst(s, PHOTON_SKY_ATMOSPHERE,
                    "$1\n"
                        + "    if (curiosityMoonParams.x > 0.001 && sun_dir.y < 0.12) {\n"
                        + "        float cm_sky_w = curiosityMoonParams.x * smoothstep(0.12, -0.06, sun_dir.y);\n"
                        + "        float cm_horizon = exp(-4.5 * max(ray_dir.y, 0.0));\n"
                        + "        vec3 cm_sky_tint = curiosityMoonParams.w > 0.0\n"
                        + "            ? vec3(0.028, 0.105, 0.220)\n"
                        + "            : vec3(0.155, 0.012, 0.022);\n"
                        + "        sky += cm_sky_tint * " + workMat + " * cm_sky_w * (0.35 + 0.85 * cm_horizon);\n"
                        + "    }");
            }

            Matcher biomeMatcher = PHOTON_BIOME_WATER_RETURN.matcher(s);
            if (biomeMatcher.find()) {
                StringBuffer sb = new StringBuffer();
                do {
                    String repl = "$1return mix(($2), curiosityMoonWater.rgb * " + workMat + ", curiosityMoonParams.y);";
                    biomeMatcher.appendReplacement(sb, repl);
                } while (biomeMatcher.find());
                biomeMatcher.appendTail(sb);
                s = sb.toString();
            }

            s = replaceFirst(s, PHOTON_WATER_FOG_SIMPLE_SCATTER,
                "$1$2\n"
                    + "    absorption_coeff = mix(absorption_coeff, curiosityMoonWater.rgb * " + workMat + ", curiosityMoonParams.y);\n"
                    + "    scattering_coeff *= curiosityMoonWater.w;");

            // Add balanced crimson blood / luminous azure water glow directly to scattering
            s = replaceFirst(s, PHOTON_WATER_FOG_SIMPLE_RETURN,
                "$1vec3 cm_water_emit = (curiosityMoonParams.w > 0.0\n"
                    + "        ? vec3(0.014, 0.16, 0.34)\n"
                    + "        : vec3(0.18, 0.006, 0.010)) * " + workMat + ";\n"
                    + "    float cm_water_depth = 1.0 - exp(-0.32 * dist);\n"
                    + "    scattering += cm_water_emit * (curiosityMoonParams.y * cm_water_depth * (0.22 + 0.78 * max(light_levels.y, 0.15)));\n"
                    + "    $2");

            s = replaceFirst(s, PHOTON_WATER_FOG_VL,
                "$1$2\n"
                    + "    $3\n"
                    + "    absorption_coeff = mix(absorption_coeff, curiosityMoonWater.rgb * " + workMat + ", curiosityMoonParams.y);\n"
                    + "    scattering_coeff *= curiosityMoonWater.w;\n"
                    + "    vec3 extinction_coeff = absorption_coeff + scattering_coeff;");

            s = replaceFirst(s, PHOTON_WATER_FOG_VL_RETURN,
                "$1vec3 cm_vl_emit = (curiosityMoonParams.w > 0.0\n"
                    + "        ? vec3(0.010, 0.12, 0.24)\n"
                    + "        : vec3(0.13, 0.004, 0.007)) * " + workMat + ";\n"
                    + "    scattering += cm_vl_emit * (curiosityMoonParams.y * (1.0 - exp(-0.15 * ray_length)));\n"
                    + "    $2");
        }

        if (s.contains("get_fog_parameters") && s.contains("mie_extinction_coeff")) {
            s = replaceFirst(s, PHOTON_OVERWORLD_FOG_RETURN,
                "$1float cm_fog_k = curiosityFogParams.x * curiosityFogParams.y;\n"
                    + "    params.mie_scattering_coeff += vec3(0.095 * cm_fog_k);\n"
                    + "    params.mie_extinction_coeff += vec3(0.110 * cm_fog_k);\n"
                    + "    params.rayleigh_scattering_coeff += vec3(0.038 * cm_fog_k);\n"
                    + "    $2");
        }

        return s;
    }

    private static String patchComplementary(String source) {
        String s = source;

        if (s.contains("vsBrightness")) {
            s = replaceAll(s, COMP_CLEAR_LIGHT,
                "$1mix(nightClearLightColor, curiosityMoonLight.rgb * (0.42 + 0.25 * vsBrightness), curiosityMoonParams.x)");
            s = replaceAll(s, COMP_CLEAR_AMBIENT,
                "$1mix(nightClearAmbientColor, curiosityMoonLight.rgb * (0.34 + 0.22 * vsBrightness), curiosityMoonParams.x * 0.92)");
            s = replaceAll(s, COMP_RAIN_LIGHT,
                "$1mix(nightRainLightColor, curiosityMoonLight.rgb * (0.24 + 0.16 * vsBrightness), curiosityMoonParams.x)");
            s = replaceAll(s, COMP_RAIN_AMBIENT,
                "$1mix(nightRainAmbientColor, curiosityMoonLight.rgb * (0.30 + 0.18 * vsBrightness), curiosityMoonParams.x * 0.90)");
            s = replaceAll(s, COMP_WATER_FOG_COLOR,
                "$1mix(($2), (curiosityMoonParams.w > 0.0 ? vec3(0.16, 0.56, 0.85) : vec3(0.58, 0.04, 0.065)) * (0.28 + 0.14 * vsBrightness), curiosityMoonParams.y);");
        }

        if (s.contains("glColorM")) {
            String waterEmit = s.contains("emission")
                ? "\n    emission = max(emission, (curiosityMoonParams.w > 0.0 ? 0.26 : 0.20) * curiosityMoonParams.y);"
                : "";
            s = replaceAll(s, COMP_WATER_COLOR_MUL,
                "$1mix(glColorM, curiosityMoonParams.w > 0.0 ? vec3(0.24, 0.78, 1.00) : vec3(0.74, 0.045, 0.070), curiosityMoonParams.y);"
                    + waterEmit);
        }

        if (s.contains("lViewPos") && s.contains("isEyeInWater") && s.contains("altitudeFactor")) {
            s = replaceFirst(s, COMP_ATM_FOG_MUL,
                "$1float cm_fog_d = max(lViewPos - 2.5, 0.0) * 0.044 * curiosityFogParams.y;\n"
                    + "    fog = max(fog, (1.0 - exp(-pow(cm_fog_d, 1.25))) * curiosityFogParams.x * float(isEyeInWater == 0) * 0.96);\n"
                    + "    $2");
        }

        return s;
    }

    private static String patchBliss(String source) {
        String s = source;

        if (s.contains("lightSourceColor")) {
            s = replaceFirst(s, BLISS_MOON_COLOR_ASSIGN,
                "$1\n\tmoonColor = mix(moonColor, curiosityMoonLight.rgb * (length(moonColor) * 1.45 + 0.0022), curiosityMoonParams.x) * curiosityMoonLight.w;");
        }

        if (s.contains("scatteringMoon") && s.contains("sunVector")) {
            s = replaceFirst(s, BLISS_ATMOSPHERE_RETURN,
                "$1vec3 cm_bliss_sky = curiosityMoonParams.w > 0.0 ? vec3(0.08, 0.34, 0.72) : vec3(0.48, 0.032, 0.048);\n"
                    + "\tscattering += (scatteringMoon * 65.0 + vec3(0.0018) * max(0.0, -sunVector.y * 2.5)) * cm_bliss_sky * curiosityMoonParams.x;\n"
                    + "\t$2");
        }

        s = replaceAll(s, BLISS_WATER_EPSILON,
            "$1mix($2, curiosityMoonWater.rgb, curiosityMoonParams.y);");

        s = replaceAll(s, BLISS_WATER_BG_REFLECT,
            "$1mix($2, curiosityMoonWater.rgb, curiosityMoonParams.y)");

        if (s.contains("waterEpsilon") && s.contains("scatterCoef")) {
            s = replaceFirst(s, BLISS_WATER_COLOR_SCATTER,
                "$1\n\tscatterCoef = mix(scatterCoef, curiosityMoonParams.w > 0.0 ? vec3(0.025, 0.18, 0.36) : vec3(0.18, 0.010, 0.015), curiosityMoonParams.y);");
        }

        if (s.contains("cloudVol") && s.contains("uniformFog")) {
            s = replaceFirst(s, BLISS_CLOUD_VOL_RETURN,
                "$1uniformFog += 0.24 * curiosityFogParams.x * curiosityFogParams.y;\n\t$2");
        }

        return s;
    }

    private static String patchOtherPackFog(String source) {
        String s = source;

        // Solas Shader (getNormalFog)
        if (s.contains("getNormalFog") && s.contains("distanceMult") && s.contains("isEyeInWater")) {
            s = replaceFirst(s, SOLAS_NORMAL_FOG_CLAMP,
                "$1\n"
                    + "    float cm_solas_d = max(lViewPos - 2.5, 0.0) * 0.044 * curiosityFogParams.y;\n"
                    + "    fog = max(fog, (1.0 - exp(-pow(cm_solas_d, 1.25))) * curiosityFogParams.x * float(isEyeInWater == 0) * 0.95);");
        }

        // VanillaPlus (getFog)
        if (s.contains("getFog(") && s.contains("fogFalloff") && s.contains("saturate(alpha)")) {
            s = replaceFirst(s, VANILLAPLUS_GET_FOG,
                "$1\n    float cm_vp_dist = dist;$2"
                    + "float cm_vp_f = (1.0 - exp(-pow(max(cm_vp_dist - 2.5, 0.0) * 0.044 * curiosityFogParams.y, 1.25))) * curiosityFogParams.x * 0.95;\n"
                    + "    alpha = max(alpha, cm_vp_f);\n    $3");
        }

        // MakeUp-UltraFast & E-LITE (fog_vertex.glsl)
        if (s.contains("frogAdjust") && s.contains("gl_FogFragCoord")) {
            s = replaceFirst(s, MAKEUP_FROG_ADJUST,
                "$1\n"
                    + "    frogAdjust = max(frogAdjust, (1.0 - exp(-pow(max(gl_FogFragCoord - 2.5, 0.0) * 0.044 * curiosityFogParams.y, 1.25))) * curiosityFogParams.x * 0.95);");
        }

        // I Like Vanilla (getBorderFogAmount)
        if (s.contains("getBorderFogAmount") && s.contains("isEyeInWater")) {
            s = replaceFirst(s, ILV_BORDER_FOG_RETURN,
                "$1float cm_ilv_d = max(length(playerPos) - 2.5, 0.0) * 0.044 * curiosityFogParams.y;\n"
                    + "\tfogAmount = max(fogAmount, (1.0 - exp(-pow(cm_ilv_d, 1.25))) * curiosityFogParams.x * float(isEyeInWater == 0) * 0.95);\n\t$2");
        }

        return s;
    }

    private static String patchFallbackFinal(String source) {
        String outRgbExpr = null;
        if (source.contains("gl_FragData[0]")) {
            outRgbExpr = "gl_FragData[0].rgb";
        } else if (source.contains("gl_FragColor")) {
            outRgbExpr = "gl_FragColor.rgb";
        } else {
            Matcher outMatcher = OUT_VEC.matcher(stripBlockComments(source));
            if (outMatcher.find()) {
                outRgbExpr = outMatcher.group(2) + ".rgb";
            }
        }
        if (outRgbExpr == null) {
            return source;
        }
        Matcher mainMatcher = MAIN_DECL.matcher(source);
        if (!mainMatcher.find()) {
            return source;
        }
        String renamed = source.substring(0, mainMatcher.start())
            + "void curiosity_orig_main()"
            + source.substring(mainMatcher.end());

        return renamed + "\nvoid main() {\n"
            + "    curiosity_orig_main();\n"
            + "    if (curiosityMoonParams.x > 0.001) {\n"
            + "        vec3 cm_c = " + outRgbExpr + ";\n"
            + "        float cm_lum = dot(cm_c, vec3(0.2126, 0.7152, 0.0722));\n"
            + "        float cm_em = 1.0 - smoothstep(0.55, 1.05, max(cm_c.r, max(cm_c.g, cm_c.b)));\n"
            + "        float cm_grade = curiosityMoonParams.x * (0.30 + 0.36 * cm_em);\n"
            + "        vec3 cm_tinted = curiosityMoonParams.w > 0.0\n"
            + "            ? cm_c * vec3(0.76, 0.98, 1.24) + vec3(0.012, 0.042, 0.078) * (1.0 - cm_lum)\n"
            + "            : cm_c * vec3(1.22, 0.56, 0.58) + vec3(0.065, 0.005, 0.009) * (1.0 - cm_lum);\n"
            + "        " + outRgbExpr + " = mix(cm_c, max(cm_tinted, vec3(0.0)), cm_grade);\n"
            + "    }\n"
            + "}\n";
    }

    private static String replaceFirst(String source, Pattern pattern, String replacement) {
        Matcher matcher = pattern.matcher(source);
        return matcher.find() ? matcher.replaceFirst(replacement) : source;
    }

    private static String replaceAll(String source, Pattern pattern, String replacement) {
        Matcher matcher = pattern.matcher(source);
        return matcher.find() ? matcher.replaceAll(replacement) : source;
    }

    private static String stripBlockComments(String source) {
        return BLOCK_COMMENT.matcher(source).replaceAll("");
    }

    static String insertUniformDeclarations(String source) {
        StringBuilder decls = new StringBuilder();
        for (String name : MOON_UNIFORMS) {
            if (source.contains(name)) {
                decls.append("uniform vec4 ").append(name).append(";\n");
            }
        }
        if (decls.isEmpty()) {
            return source;
        }
        int pos = 0;
        int len = source.length();
        Matcher versionMatcher = VERSION_LINE.matcher(source);
        if (versionMatcher.find()) {
            pos = versionMatcher.end();
        }
        boolean inComment = false;
        while (pos < len) {
            int lineEnd = source.indexOf('\n', pos);
            int next = lineEnd == -1 ? len : lineEnd + 1;
            String rawLine = source.substring(pos, lineEnd == -1 ? len : lineEnd);
            String line = rawLine.endsWith("\r") ? rawLine.substring(0, rawLine.length() - 1) : rawLine;
            String trimmed = line.trim();
            if (inComment) {
                if (trimmed.contains("*/")) {
                    inComment = false;
                }
                pos = next;
                continue;
            }
            if (trimmed.startsWith("/*")) {
                if (!trimmed.contains("*/")) {
                    inComment = true;
                }
                pos = next;
                continue;
            }
            if (trimmed.isEmpty() || HEADER_LINE.matcher(line).matches()) {
                pos = next;
                continue;
            }
            break;
        }
        return source.substring(0, pos) + decls + source.substring(pos);
    }
}
