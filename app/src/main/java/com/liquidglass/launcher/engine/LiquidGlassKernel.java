package com.liquidglass.launcher.engine;

/**
 * Pure Java 3D optical liquid-glass pixel shader kernel (v2.0).
 *
 * Upgraded to match close-up molten crystal sculptures:
 *  - Larger, chunkier transparent wavy crystal outer layer (user-scalable via bezelScale)
 *  - App-color-matched vivid border line along outer glass edge & internal fold creases
 *  - Richer 3D glossy convex inner dome with crisp specular crescent & glowing inner collar
 *  - High-contrast blown-glass refractive arcs + chromatic dispersion rainbow fire
 *  - Warm/colored floor caustic reflection pool beneath the crystal base
 */
public final class LiquidGlassKernel {
    public static final int BEVEL_WAVY_MOLTEN = 0;
    public static final int BEVEL_CRYSTAL_BUBBLE = 1;
    public static final int BEVEL_FACETED_DEWDROP = 2;
    public static final int BEVEL_SOFT_LIQUID = 3;

    private static final int LUT_SIZE = 512;
    private static final int RING_SAMPLES = 360;
    private static final float TWO_PI = (float) (Math.PI * 2.0);
    private static final float PI = (float) Math.PI;

    private LiquidGlassKernel() {}

    public static final class Params {
        public int bevelStyle = BEVEL_WAVY_MOLTEN;
        public float rimIntensity = 0.92f;     // 0..1
        public float causticStrength = 0.92f;  // 0..1
        public float domeGloss = 0.90f;        // 0..1
        public float bezelSize = 0.72f;        // 0..1 controls transparent outer layer width (default large!)
        public float borderColorMatch = 0.92f; // 0..1 how strongly outer rim border matches app color
        public int tintColor = 0xFFFFFFFF;     // ARGB glass tint
        public float tintAmount = 0.0f;        // 0..0.35
        public int seed = 1337;
    }

    public static final class Output {
        public final int[] pixels;
        public final int dominantColor;
        public final int accentColor;

        public Output(int[] pixels, int dominantColor, int accentColor) {
            this.pixels = pixels;
            this.dominantColor = dominantColor;
            this.accentColor = accentColor;
        }
    }

    public static Output render(int[] srcPixels, int size, Params p) {
        int[] dst = new int[size * size];

        final float cx = size * 0.50f;
        final float cy = size * 0.472f;

        // Larger, chunkier transparent wavy glass outer ring around a crisp 3D glossy dome!
        final float bSize = clampf(p.bezelSize, 0f, 1f);
        final float domeR = size * (0.312f - bSize * 0.056f);        // ~0.272 at default 0.72
        final float baseOuterR = size * (0.408f + bSize * 0.032f);   // ~0.431 at default 0.72 -> wide 0.159 bezel!
        final float srcDomeR = size * 0.304f;                        // source icon is drawn at consistent dome size

        final float[] outerLUT = new float[LUT_SIZE];
        final float[] lobeHeightLUT = new float[LUT_SIZE];
        buildContourLUT(outerLUT, lobeHeightLUT, baseOuterR, size, p.seed, p.bevelStyle, bSize);

        // Extract per-angle icon edge color ring (so Instagram has magenta/pink top & coral/orange bottom-left!)
        final float[] ringR = new float[RING_SAMPLES];
        final float[] ringG = new float[RING_SAMPLES];
        final float[] ringB = new float[RING_SAMPLES];
        int[] domOut = extractColorProfile(srcPixels, size, cx, cy, srcDomeR, ringR, ringG, ringB);
        int domColor = domOut[0];
        int accentColor = domOut[1];

        final float domRf = ((domColor >> 16) & 0xFF) / 255f;
        final float domGf = ((domColor >> 8) & 0xFF) / 255f;
        final float domBf = (domColor & 0xFF) / 255f;

        final float tintRf = ((p.tintColor >> 16) & 0xFF) / 255f;
        final float tintGf = ((p.tintColor >> 8) & 0xFF) / 255f;
        final float tintBf = (p.tintColor & 0xFF) / 255f;
        final float tintAmt = clampf(p.tintAmount, 0f, 0.38f);
        final float matchAmt = clampf(p.borderColorMatch, 0f, 1f);

        // Studio lighting vectors matching close-up Instagram/Pinterest glass photography
        final float lx1 = -0.48f, ly1 = -0.72f, lz1 = 0.50f;  // Primary top-left key
        final float lx2 = 0.66f, ly2 = 0.56f, lz2 = 0.50f;    // Warm/cool right-lower studio bounce
        final float lx3 = 0.52f, ly3 = -0.74f, lz3 = 0.42f;   // Crisp top-right rim light (like IG close-up!)

        float h1x = lx1, h1y = ly1, h1z = lz1 + 1f;
        float h1l = (float) Math.sqrt(h1x * h1x + h1y * h1y + h1z * h1z);
        h1x /= h1l; h1y /= h1l; h1z /= h1l;

        float h2x = lx2, h2y = ly2, h2z = lz2 + 1f;
        float h2l = (float) Math.sqrt(h2x * h2x + h2y * h2y + h2z * h2z);
        h2x /= h2l; h2y /= h2l; h2z /= h2l;

        float h3x = lx3, h3y = ly3, h3z = lz3 + 1f;
        float h3l = (float) Math.sqrt(h3x * h3x + h3y * h3y + h3z * h3z);
        h3x /= h3l; h3y /= h3l; h3z /= h3l;

        final float rimBoost = 0.48f + 0.72f * clampf(p.rimIntensity, 0f, 1f);
        final float causticAmt = clampf(p.causticStrength, 0f, 1f);
        final float glossAmt = clampf(p.domeGloss, 0f, 1f);
        final float invDomeR = 1f / domeR;
        final float domeToSrc = srcDomeR / domeR;
        final float aaWidth = Math.max(1.0f, size * 0.0085f);
        final float shadowShiftY = size * 0.048f;
        final float causticShiftY = size * 0.062f;
        final float shadowRadius = baseOuterR * 1.12f;
        final float seedPhase = ((p.seed & 0xFFFF) / 65535f) * TWO_PI;

        for (int py = 0; py < size; py++) {
            float dy = py + 0.5f - cy;
            float dyShadow = py + 0.5f - (cy + shadowShiftY);
            float dyCaustic = py + 0.5f - (cy + causticShiftY);

            int rowOff = py * size;
            for (int px = 0; px < size; px++) {
                float dx = px + 0.5f - cx;
                float r = (float) Math.sqrt(dx * dx + dy * dy);
                float angle = (float) Math.atan2(dy, dx);
                if (angle < 0f) angle += TWO_PI;

                float normAngle = angle / TWO_PI;
                float outerR = sampleLUT(outerLUT, normAngle);
                float outerSlope = sampleLUTSlope(outerLUT, normAngle, size);
                float shellWidth = Math.max(1f, outerR - domeR);

                // Soft dark contact shadow + vivid glowing colored caustic floor pool underneath
                float sDist = (float) Math.sqrt(dx * dx + dyShadow * dyShadow * 1.25f);
                float contactShadow = 0f;
                if (sDist < shadowRadius * 1.12f) {
                    float st = sDist / (shadowRadius * 1.06f);
                    float raw = clampf(1f - st, 0f, 1f);
                    contactShadow = raw * raw * raw * 0.30f;
                    if (r >= outerR * 0.88f && dy > 0f) {
                        float dLip = (r - outerR * 1.015f) / (size * 0.036f);
                        contactShadow += (float) Math.exp(-dLip * dLip) * 0.22f * (dy / Math.max(1f, r));
                    }
                }

                float cDist = (float) Math.sqrt(dx * dx + dyCaustic * dyCaustic * 1.15f);
                float causticAlpha = 0f;
                float cR = domRf, cG = domGf, cB = domBf;
                if (causticAmt > 0.01f && cDist < shadowRadius * 1.18f) {
                    float ct = clampf(1f - cDist / (shadowRadius * 1.10f), 0f, 1f);
                    float dirBias = clampf(0.30f + 0.94f * (dy / Math.max(1f, r)), 0f, 1.22f);
                    float dRing = (r - outerR * 1.045f) / (size * 0.052f);
                    float ringPeak = (float) Math.exp(-dRing * dRing);
                    float focusArc = 0.72f + 0.28f * (float) Math.sin(angle * 7f + seedPhase);
                    causticAlpha = (ct * ct * 0.18f + ringPeak * 0.48f * focusArc) * dirBias * causticAmt;

                    int ri = ((int) (normAngle * RING_SAMPLES)) % RING_SAMPLES;
                    cR = lerp(domRf, ringR[ri], 0.80f);
                    cG = lerp(domGf, ringG[ri], 0.80f);
                    cB = lerp(domBf, ringB[ri], 0.80f);
                    float maxC = Math.max(cR, Math.max(cG, cB));
                    if (maxC > 0.04f) {
                        float boost = Math.min(1.6f, 1.0f / maxC);
                        cR = clampf(cR * boost, 0f, 1f);
                        cG = clampf(cG * boost, 0f, 1f);
                        cB = clampf(cB * boost, 0f, 1f);
                    }
                }

                float bgA = clampf(contactShadow + causticAlpha * 0.50f, 0f, 0.90f);
                float bgR = 0f, bgG = 0f, bgB = 0f;
                if (bgA > 0.001f) {
                    float shW = contactShadow * 0.025f;
                    float caW = causticAlpha * 1.28f;
                    bgR = clampf((shW + cR * caW) / (contactShadow + caW + 0.001f), 0f, 1f);
                    bgG = clampf((shW + cG * caW) / (contactShadow + caW + 0.001f), 0f, 1f);
                    bgB = clampf((shW + cB * caW) / (contactShadow + caW + 0.001f), 0f, 1f);
                }

                float distToOuter = outerR - r;
                if (distToOuter <= -aaWidth) {
                    dst[rowOff + px] = packARGB(bgA, bgR, bgG, bgB);
                    continue;
                }

                float outerCov = smoothstep(-aaWidth, aaWidth, distToOuter);
                float rx = r > 0.001f ? dx / r : 1f;
                float ry = r > 0.001f ? dy / r : 0f;
                float tx = -ry, ty = rx;

                float fR, fG, fB, fA;

                if (r < domeR - aaWidth) {
                    // ======== INNER ULTRA-3D GLOSSY CONVEX DOME ========
                    float u = r * invDomeR; // 0..1
                    // Smooth spherical magnifying glass curvature
                    float lensU = u * (1f - 0.075f * u * u);
                    float sx = cx + rx * lensU * domeR * domeToSrc;
                    float sy = cy + ry * lensU * domeR * domeToSrc;
                    int iconCol = sampleBilinear(srcPixels, size, sx, sy);

                    float iA = ((iconCol >>> 24) & 0xFF) / 255f;
                    float iR = ((iconCol >> 16) & 0xFF) / 255f;
                    float iG = ((iconCol >> 8) & 0xFF) / 255f;
                    float iB = (iconCol & 0xFF) / 255f;

                    if (iA < 0.99f) {
                        float fillShade = 0.86f + 0.28f * (1f - u);
                        iR = lerp(domRf * fillShade, iR, iA);
                        iG = lerp(domGf * fillShade, iG, iA);
                        iB = lerp(domBf * fillShade, iB, iA);
                    }

                    // 3D sphere shading (richer convex button volume like Instagram close-up!)
                    float nz = (float) Math.sqrt(Math.max(0.06f, 1f - 0.78f * u * u));
                    float nx = rx * u * 0.90f;
                    float ny = ry * u * 0.90f;

                    float ndl1 = Math.max(0f, nx * lx1 + ny * ly1 + nz * lz1);
                    float ndl3 = Math.max(0f, nx * lx3 + ny * ly3 + nz * lz3);
                    float shade = 0.92f + 0.16f * ndl1 + 0.08f * ndl3 - 0.22f * (u * u * u);

                    // Crisp 3D glossy studio reflection arcs along dome shoulder (just like IG/Pinterest close-ups!)
                    float dShoulderTop = (u - 0.83f) / 0.085f;
                    float shoulderArcTR = (float) Math.exp(-dShoulderTop * dShoulderTop)
                            * clampf((rx * 0.62f - ry * 0.78f) * 1.45f - 0.25f, 0f, 1f);
                    float shoulderArcTL = (float) Math.exp(-dShoulderTop * dShoulderTop)
                            * clampf((-rx * 0.55f - ry * 0.84f) * 1.25f - 0.20f, 0f, 1f);

                    float glossyWash = smoothstep(0.10f, 0.92f, -ny) * smoothstep(0.08f, 0.85f, u) * 0.14f;
                    float botBounce = (u * u * u * u) * Math.max(0f, ry * 0.90f + 0.10f) * 0.34f * causticAmt;

                    // Crisp glowing inner collar separating the 3D dome from the thick clear crystal ring!
                    float dCollar = (u - 0.93f) / 0.052f;
                    float collarGlow = (float) Math.exp(-dCollar * dCollar) * 0.42f * glossAmt;
                    float crease = smoothstep(0.90f, 1.0f, u) * 0.26f * rimBoost;

                    float totalGloss = (shoulderArcTR * 0.58f + shoulderArcTL * 0.38f + glossyWash + collarGlow) * glossAmt;
                    fR = iR * shade + totalGloss + botBounce * (0.45f + 0.55f * domRf);
                    fG = iG * shade + totalGloss + botBounce * (0.45f + 0.55f * domGf);
                    fB = iB * shade + totalGloss * 1.04f + botBounce * (0.45f + 0.55f * domBf);

                    fR *= (1f - crease);
                    fG *= (1f - crease);
                    fB *= (1f - crease);

                    if (tintAmt > 0.01f) {
                        fR = lerp(fR, tintRf, tintAmt * 0.18f);
                        fG = lerp(fG, tintGf, tintAmt * 0.18f);
                        fB = lerp(fB, tintBf, tintAmt * 0.18f);
                    }
                    fA = 1.0f;

                } else {
                    // ======== LARGE TRANSPARENT WAVY CRYSTAL LAYER WITH APP-COLOR BORDER LINE ========
                    float t = clampf((r - domeR) / shellWidth, 0f, 1f); // 0=inner dome, 1=outer border lip

                    // Sculptural thick blown-glass profile (two lush curved ridges like IG/Pinterest close-ups!)
                    float arch = (float) Math.cos(t * PI);
                    float doubleRidge = (float) Math.sin(t * PI * 3.15f) * 0.62f;
                    float outerLipSteep = (t > 0.72f) ? -((t - 0.72f) / 0.28f) * 1.50f : 0f;
                    float innerLipSteep = (t < 0.15f) ? ((0.15f - t) / 0.15f) * 1.15f : 0f;

                    float radialSlope = -(arch * 1.28f + doubleRidge + outerLipSteep + innerLipSteep);
                    float innerSmooth = smoothstep(0.0f, 0.24f, t);
                    float angPerturb = outerSlope * (0.72f + 1.45f * t) * innerSmooth;
                    float foldWave = (float) Math.sin(angle * 8f + seedPhase + t * 3.8f) * 0.28f * innerSmooth;

                    float nx = rx * radialSlope + tx * (angPerturb + foldWave);
                    float ny = ry * radialSlope + ty * (angPerturb + foldWave);
                    float nz = 0.76f;
                    float nLen = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
                    nx /= nLen; ny /= nLen; nz /= nLen;

                    float oneMinusNz = 1f - Math.max(0f, nz);
                    float fresnel = 0.08f + 0.92f * oneMinusNz * oneMinusNz * oneMinusNz;

                    // Snell RGB chromatic refraction sampling app's angular color ring!
                    float refractShift = 0.052f * nx + 0.018f * (float) Math.sin(angle * 6f + seedPhase);
                    float dispSpread = 0.028f * (0.35f + 0.95f * t) * rimBoost;

                    float refR = sampleRing(ringR, normAngle + refractShift - dispSpread);
                    float refG = sampleRing(ringG, normAngle + refractShift);
                    float refB = sampleRing(ringB, normAngle + refractShift + dispSpread);

                    // Vivid vibrant color saturation for refracted app-color glass edges & border line!
                    float rMx = Math.max(refR, Math.max(refG, refB));
                    float rMn = Math.min(refR, Math.min(refG, refB));
                    float borderR = refR, borderG = refG, borderB = refB;
                    if (rMx - rMn > 0.03f) {
                        float rMid = (rMx + rMn) * 0.5f;
                        borderR = clampf(rMid + (refR - rMid) * 1.62f, 0f, 1f);
                        borderG = clampf(rMid + (refG - rMid) * 1.62f, 0f, 1f);
                        borderB = clampf(rMid + (refB - rMid) * 1.62f, 0f, 1f);
                        // Brighten slightly so colored glass border pops dramatically on dark AND light walls!
                        float bMax = Math.max(borderR, Math.max(borderG, borderB));
                        if (bMax > 0.05f && bMax < 0.90f) {
                            float lift = Math.min(1.42f, 0.92f / bMax);
                            borderR = clampf(borderR * lift, 0f, 1f);
                            borderG = clampf(borderG * lift, 0f, 1f);
                            borderB = clampf(borderB * lift, 0f, 1f);
                        }
                    } else {
                        // Near-monochrome app (e.g. X/black/white) -> crisp luminous ice-silver tinted border
                        borderR = lerp(domRf, 0.82f, 0.55f);
                        borderG = lerp(domGf, 0.88f, 0.55f);
                        borderB = lerp(domBf, 0.98f, 0.55f);
                    }

                    // Keep mid-shell wide & transparently crystal-clear!
                    float dInnerHalo = (t - 0.12f) / 0.16f;
                    float innerHalo = (float) Math.exp(-dInnerHalo * dInnerHalo);
                    float dOuterBorder = (t - 0.91f) / 0.075f;
                    float outerBorderLine = (float) Math.exp(-dOuterBorder * dOuterBorder); // crisp app-colored outer stroke!
                    float dSubBorder = (t - 0.78f) / 0.068f;
                    float subBorderArc = (float) Math.exp(-dSubBorder * dSubBorder);

                    float glassBaseR = 0.94f, glassBaseG = 0.96f, glassBaseB = 1.00f;
                    if (tintAmt > 0.01f) {
                        glassBaseR = lerp(glassBaseR, tintRf, tintAmt * 0.65f);
                        glassBaseG = lerp(glassBaseG, tintGf, tintAmt * 0.65f);
                        glassBaseB = lerp(glassBaseB, tintBf, tintAmt * 0.65f);
                    }

                    float bodyColorMix = clampf((0.12f + 0.62f * innerHalo + 0.58f * subBorderArc)
                            * (0.45f + 0.55f * causticAmt), 0f, 0.95f);
                    fR = lerp(glassBaseR, borderR, bodyColorMix * 0.78f);
                    fG = lerp(glassBaseG, borderG, bodyColorMix * 0.78f);
                    fB = lerp(glassBaseB, borderB, bodyColorMix * 0.78f);

                    // Sculptural dark refractive internal crystal folds (rich deep app-color tinted, NOT gray!)
                    float dInRing = (t - 0.042f) / 0.045f;
                    float darkInnerRing = (float) Math.exp(-dInRing * dInRing) * 0.58f;
                    float dMidFold = (t - 0.50f) / 0.062f;
                    float darkMidFold = (float) Math.exp(-dMidFold * dMidFold)
                            * (0.50f + 0.28f * Math.max(0f, (float) Math.cos(angle * 8f + seedPhase)));
                    float darkFold2 = (float) Math.exp(-Math.pow((t - 0.67f) / 0.045f, 2))
                            * (0.34f + 0.24f * Math.max(0f, (float) Math.sin(angle * 9f + seedPhase)));
                    float darkEdgeDepth = smoothstep(0.84f, 0.99f, t) * 0.36f * (1f - matchAmt * 0.45f);
                    float darkAbsorb = clampf((darkInnerRing + darkMidFold + darkFold2 + darkEdgeDepth) * rimBoost * 0.85f, 0f, 0.86f);

                    float deepR = borderR * 0.24f + 0.01f;
                    float deepG = borderG * 0.24f + 0.015f;
                    float deepB = borderB * 0.26f + 0.025f;
                    fR = lerp(fR, deepR, darkAbsorb);
                    fG = lerp(fG, deepG, darkAbsorb);
                    fB = lerp(fB, deepB, darkAbsorb);

                    // ===== DEDICATED APP-COLOR-MATCHED JEWEL CRYSTAL BORDER LINE! =====
                    // Sleek, hyper-glossy colored crystal rim matching each app's exact colors (not flat neon!)
                    float dThinBorder = (t - 0.935f) / 0.048f;
                    float thinOuterLine = (float) Math.exp(-dThinBorder * dThinBorder);
                    float dInnerRimGlow = (t - 0.82f) / 0.085f;
                    float innerColorEdge = (float) Math.exp(-dInnerRimGlow * dInnerRimGlow) * 0.65f;
                    float borderStrength = Math.max(thinOuterLine, innerColorEdge * 0.72f);
                    float crispBorderMix = clampf(borderStrength * matchAmt * rimBoost * 0.92f, 0f, 0.92f);

                    // Jewel-glass shade: richer deep hue at the very lip, luminous crystal glow just inside!
                    float edgeShade = 0.68f + 0.38f * (1f - smoothstep(0.90f, 1.0f, t));
                    fR = lerp(fR, clampf(borderR * edgeShade, 0f, 1f), crispBorderMix);
                    fG = lerp(fG, clampf(borderG * edgeShade, 0f, 1f), crispBorderMix);
                    fB = lerp(fB, clampf(borderB * edgeShade, 0f, 1f), crispBorderMix);

                    // Subtle prism edge sparkle on high-slope ripples
                    float slopeEnergy = clampf(Math.abs(outerSlope) * 1.6f + subBorderArc * 0.45f, 0f, 1f);
                    float prism = slopeEnergy * fresnel * 0.30f * causticAmt;
                    fR += prism * (0.55f + 0.45f * (float) Math.sin(angle * 5f + seedPhase));
                    fG += prism * (0.55f + 0.45f * (float) Math.sin(angle * 5f + seedPhase + 2.1f));
                    fB += prism * (0.55f + 0.45f * (float) Math.sin(angle * 5f + seedPhase + 4.2f));

                    // Razor-sharp studio glass specular ribbons riding ON TOP of the colored border!
                    float hd1 = Math.max(0f, nx * h1x + ny * h1y + nz * h1z);
                    float hd2 = Math.max(0f, nx * h2x + ny * h2y + nz * h2z);
                    float hd3 = Math.max(0f, nx * h3x + ny * h3y + nz * h3z);

                    float spec1 = hd1 > 0.56f ? (float) Math.pow(hd1, 72f) : 0f;
                    float spec1Broad = hd1 > 0.25f ? (float) Math.pow(hd1, 14f) : 0f;
                    float spec2 = hd2 > 0.54f ? (float) Math.pow(hd2, 42f) : 0f;
                    float spec3 = hd3 > 0.56f ? (float) Math.pow(hd3, 76f) : 0f;

                    float dCrest = (t - 0.72f) / 0.042f;
                    float crestRibbon = (float) Math.exp(-dCrest * dCrest)
                            * (0.40f + 0.60f * Math.max(0f, -nx * 0.58f - ny * 0.66f + nz * 0.34f));
                    float dOuterGlint = (t - 0.90f) / 0.028f;
                    float outerGlint = (float) Math.exp(-dOuterGlint * dOuterGlint)
                            * Math.max(0f, (-nx * 0.45f - ny * 0.70f) * 0.95f + 0.25f) * 0.72f;
                    float dInRib = (t - 0.24f) / 0.042f;
                    float innerRibbon = (float) Math.exp(-dInRib * dInRib)
                            * (0.30f + 0.70f * Math.max(0f, nx * 0.45f + ny * 0.52f + 0.25f));

                    float specTotal = (spec1 * 1.95f + spec1Broad * 0.28f + spec2 * 1.15f
                            + spec3 * 1.50f + crestRibbon * 0.88f + outerGlint + innerRibbon * 0.60f) * rimBoost;

                    fR += specTotal;
                    fG += specTotal * 1.01f;
                    fB += specTotal * 1.03f;

                    // Crystal transparency: wide crystal-clear interior + jewel colored rim + gleaming highlights!
                    float bodyAlpha = 0.12f
                            + 0.26f * innerHalo
                            + 0.50f * darkAbsorb
                            + 0.72f * crispBorderMix
                            + 0.28f * fresnel
                            + 0.64f * Math.min(1f, specTotal);
                    fA = clampf(bodyAlpha * (0.74f + 0.28f * rimBoost), 0.12f, 0.99f);

                    // Seamless anti-aliased inner dome crease (zero pixel stippling!)
                    if (r < domeR + aaWidth) {
                        float blend = smoothstep(domeR - aaWidth, domeR + aaWidth, r);
                        float lensEdge = 1f - 0.075f;
                        int iconCol = sampleBilinear(srcPixels, size,
                                cx + rx * lensEdge * domeR * domeToSrc,
                                cy + ry * lensEdge * domeR * domeToSrc);
                        float iR = ((iconCol >> 16) & 0xFF) / 255f * 0.76f;
                        float iG = ((iconCol >> 8) & 0xFF) / 255f * 0.76f;
                        float iB = (iconCol & 0xFF) / 255f * 0.76f;
                        fR = lerp(iR, fR, blend);
                        fG = lerp(iG, fG, blend);
                        fB = lerp(iB, fB, blend);
                        fA = lerp(1.0f, fA, blend);
                    }
                }

                float srcA = fA * outerCov;
                float outA = srcA + bgA * (1f - srcA);
                float outR, outG, outB;
                if (outA > 0.0005f) {
                    outR = (clampf(fR, 0f, 1f) * srcA + bgR * bgA * (1f - srcA)) / outA;
                    outG = (clampf(fG, 0f, 1f) * srcA + bgG * bgA * (1f - srcA)) / outA;
                    outB = (clampf(fB, 0f, 1f) * srcA + bgB * bgA * (1f - srcA)) / outA;
                } else {
                    outR = outG = outB = 0f;
                }
                dst[rowOff + px] = packARGB(outA, outR, outG, outB);
            }
        }

        return new Output(dst, domColor, accentColor);
    }

    private static void buildContourLUT(float[] outerLUT, float[] heightLUT, float baseR, int size,
                                        int seed, int bevelStyle, float bezelSize) {
        int s = seed;
        float p1 = nextPhase(s); s = nextSeed(s);
        float p2 = nextPhase(s); s = nextSeed(s);
        float p3 = nextPhase(s); s = nextSeed(s);
        float p4 = nextPhase(s); s = nextSeed(s);

        int k1 = 6 + (Math.abs(s) % 3); s = nextSeed(s);
        int k2 = 9 + (Math.abs(s) % 4); s = nextSeed(s);
        int k3 = 13 + (Math.abs(s) % 4);

        float ampScale = 0.85f + bezelSize * 0.35f;
        float maxAllowed = size * 0.476f;

        for (int i = 0; i < LUT_SIZE; i++) {
            float th = (i / (float) LUT_SIZE) * TWO_PI;
            float delta;
            switch (bevelStyle) {
                case BEVEL_CRYSTAL_BUBBLE:
                    delta = size * (0.011f * (float) Math.sin(k1 * th + p1)
                            + 0.005f * (float) Math.cos(3 * th + p2));
                    break;
                case BEVEL_FACETED_DEWDROP: {
                    float fac = (float) Math.cos(10 * th + p1);
                    delta = size * (0.023f * Math.signum(fac) * (float) Math.pow(Math.abs(fac), 0.72)
                            + 0.011f * (float) Math.sin(k2 * th + p2));
                    break;
                }
                case BEVEL_SOFT_LIQUID:
                    delta = size * (0.022f * (float) Math.sin(5 * th + p1)
                            + 0.012f * (float) Math.cos(7 * th + p2));
                    break;
                case BEVEL_WAVY_MOLTEN:
                default:
                    // Rich sculptural molten ripple matching Instagram & Pinterest close-ups!
                    delta = size * (0.021f * (float) Math.sin(k1 * th + p1)
                            + 0.013f * (float) Math.cos(k2 * th + p2)
                            + 0.007f * (float) Math.sin(k3 * th + p3)
                            + 0.0085f * (float) Math.sin(2 * th + p4)) * ampScale;
                    break;
            }
            float rr = baseR + delta;
            if (rr > maxAllowed) rr = maxAllowed;
            if (rr < size * 0.365f) rr = size * 0.365f;
            outerLUT[i] = rr;
            heightLUT[i] = delta;
        }

        float[] tmp = new float[LUT_SIZE];
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < LUT_SIZE; i++) {
                float a = outerLUT[(i - 1 + LUT_SIZE) % LUT_SIZE];
                float b = outerLUT[i];
                float c = outerLUT[(i + 1) % LUT_SIZE];
                tmp[i] = a * 0.25f + b * 0.50f + c * 0.25f;
            }
            System.arraycopy(tmp, 0, outerLUT, 0, LUT_SIZE);
        }
    }

    private static float sampleLUT(float[] lut, float normAngle) {
        float pos = (normAngle - (float) Math.floor(normAngle)) * LUT_SIZE;
        int i0 = ((int) pos) % LUT_SIZE;
        int i1 = (i0 + 1) % LUT_SIZE;
        float f = pos - (int) pos;
        return lut[i0] + (lut[i1] - lut[i0]) * f;
    }

    private static float sampleLUTSlope(float[] lut, float normAngle, int size) {
        float step = 1.5f / LUT_SIZE;
        float r0 = sampleLUT(lut, normAngle - step);
        float r1 = sampleLUT(lut, normAngle + step);
        return (r1 - r0) / (size * 0.055f);
    }

    private static float sampleRing(float[] ring, float normAngle) {
        float wrapped = normAngle - (float) Math.floor(normAngle);
        float pos = wrapped * RING_SAMPLES;
        int i0 = ((int) pos) % RING_SAMPLES;
        int i1 = (i0 + 1) % RING_SAMPLES;
        float f = pos - (int) pos;
        return ring[i0] + (ring[i1] - ring[i0]) * f;
    }

    private static int[] extractColorProfile(int[] src, int size, float cx, float cy, float domeR,
                                             float[] ringR, float[] ringG, float[] ringB) {
        float sumR = 0, sumG = 0, sumB = 0, sumW = 0;
        float maxSatR = 0.25f, maxSatG = 0.60f, maxSatB = 1.0f, bestScore = -1f;

        for (int i = 0; i < RING_SAMPLES; i++) {
            float th = (i / (float) RING_SAMPLES) * TWO_PI;
            float cos = (float) Math.cos(th), sin = (float) Math.sin(th);

            float cr = 0, cg = 0, cb = 0, cw = 0;
            float satBestR = 0, satBestG = 0, satBestB = 0, satBest = 0;
            for (int k = 0; k < 5; k++) {
                float rad = domeR * (0.38f + k * 0.135f);
                int col = sampleBilinear(src, size, cx + cos * rad, cy + sin * rad);
                int a = (col >>> 24) & 0xFF;
                if (a < 40) continue;
                float r = ((col >> 16) & 0xFF) / 255f;
                float g = ((col >> 8) & 0xFF) / 255f;
                float b = (col & 0xFF) / 255f;
                float mx = Math.max(r, Math.max(g, b));
                float mn = Math.min(r, Math.min(g, b));
                float sat = mx > 0.04f ? (mx - mn) / mx : 0f;
                // Prefer outer ring samples, plus strongly catch vivid interior colors on white/dark icons!
                float edgeBias = k >= 3 ? 1.55f : 0.65f;
                float w = (a / 255f) * (0.20f + sat * 2.4f) * edgeBias;
                cr += r * w; cg += g * w; cb += b * w; cw += w;
                if (sat * mx > satBest) {
                    satBest = sat * mx;
                    satBestR = r; satBestG = g; satBestB = b;
                }
            }
            if (cw > 0.01f) {
                cr /= cw; cg /= cw; cb /= cw;
                // If outer ring was mostly pale white/gray but this ray crossed a vibrant brand color (Google G!), pull it in!
                float outerMx = Math.max(cr, Math.max(cg, cb));
                float outerMn = Math.min(cr, Math.min(cg, cb));
                float outerSat = outerMx > 0.04f ? (outerMx - outerMn) / outerMx : 0f;
                if (outerSat < 0.25f && satBest > 0.30f) {
                    cr = lerp(cr, satBestR, 0.85f);
                    cg = lerp(cg, satBestG, 0.85f);
                    cb = lerp(cb, satBestB, 0.85f);
                }
            } else {
                cr = 0.85f; cg = 0.90f; cb = 0.98f;
            }
            ringR[i] = cr; ringG[i] = cg; ringB[i] = cb;

            float mx = Math.max(cr, Math.max(cg, cb));
            float mn = Math.min(cr, Math.min(cg, cb));
            float sat = mx > 0.01f ? (mx - mn) / mx : 0f;
            float score = sat * (0.4f + 0.6f * mx);
            float w = 0.25f + score * 2.5f;
            sumR += cr * w; sumG += cg * w; sumB += cb * w; sumW += w;
            if (score > bestScore) {
                bestScore = score;
                maxSatR = cr; maxSatG = cg; maxSatB = cb;
            }
        }

        // Scan interior so dark apps with bright logos (Netflix red, TikTok cyan/pink!) match border color cleanly
        for (int y = (int) (cy - domeR * 0.72f); y <= (int) (cy + domeR * 0.72f); y += Math.max(1, size / 32)) {
            if (y < 0 || y >= size) continue;
            for (int x = (int) (cx - domeR * 0.72f); x <= (int) (cx + domeR * 0.72f); x += Math.max(1, size / 32)) {
                if (x < 0 || x >= size) continue;
                int col = src[y * size + x];
                if (((col >>> 24) & 0xFF) < 120) continue;
                float r = ((col >> 16) & 0xFF) / 255f;
                float g = ((col >> 8) & 0xFF) / 255f;
                float b = (col & 0xFF) / 255f;
                float mx = Math.max(r, Math.max(g, b));
                float mn = Math.min(r, Math.min(g, b));
                float sat = mx > 0.05f ? (mx - mn) / mx : 0f;
                float score = sat * mx;
                if (score > bestScore) {
                    bestScore = score;
                    maxSatR = r; maxSatG = g; maxSatB = b;
                }
            }
        }

        float[] tmpR = new float[RING_SAMPLES];
        float[] tmpG = new float[RING_SAMPLES];
        float[] tmpB = new float[RING_SAMPLES];
        int win = 8;
        for (int i = 0; i < RING_SAMPLES; i++) {
            float sr = 0, sg = 0, sb = 0;
            for (int d = -win; d <= win; d++) {
                int j = (i + d + RING_SAMPLES) % RING_SAMPLES;
                sr += ringR[j]; sg += ringG[j]; sb += ringB[j];
            }
            float inv = 1f / (2 * win + 1);
            tmpR[i] = sr * inv; tmpG[i] = sg * inv; tmpB[i] = sb * inv;
        }
        System.arraycopy(tmpR, 0, ringR, 0, RING_SAMPLES);
        System.arraycopy(tmpG, 0, ringG, 0, RING_SAMPLES);
        System.arraycopy(tmpB, 0, ringB, 0, RING_SAMPLES);

        float dR = sumW > 0f ? sumR / sumW : 0.4f;
        float dG = sumW > 0f ? sumG / sumW : 0.65f;
        float dB = sumW > 0f ? sumB / sumW : 0.95f;

        if (bestScore > 0.16f) {
            dR = lerp(dR, maxSatR, 0.78f);
            dG = lerp(dG, maxSatG, 0.78f);
            dB = lerp(dB, maxSatB, 0.78f);
        }

        if (bestScore > 0.22f) {
            for (int i = 0; i < RING_SAMPLES; i++) {
                float lum = 0.299f * ringR[i] + 0.587f * ringG[i] + 0.114f * ringB[i];
                if (lum < 0.26f) {
                    float boost = (0.26f - lum) * 2.5f;
                    ringR[i] = lerp(ringR[i], maxSatR, clampf(boost * 0.80f, 0f, 0.80f));
                    ringG[i] = lerp(ringG[i], maxSatG, clampf(boost * 0.80f, 0f, 0.80f));
                    ringB[i] = lerp(ringB[i], maxSatB, clampf(boost * 0.80f, 0f, 0.80f));
                }
            }
        }

        int domCol = packARGB(1f, clampf(dR, 0f, 1f), clampf(dG, 0f, 1f), clampf(dB, 0f, 1f));
        int accCol = packARGB(1f, clampf(maxSatR, 0f, 1f), clampf(maxSatG, 0f, 1f), clampf(maxSatB, 0f, 1f));
        return new int[]{domCol, accCol};
    }

    private static int sampleBilinear(int[] px, int size, float x, float y) {
        x = clampf(x, 0f, size - 1.001f);
        y = clampf(y, 0f, size - 1.001f);
        int x0 = (int) x, y0 = (int) y;
        int x1 = Math.min(size - 1, x0 + 1);
        int y1 = Math.min(size - 1, y0 + 1);
        float fx = x - x0, fy = y - y0;

        int c00 = px[y0 * size + x0];
        int c10 = px[y0 * size + x1];
        int c01 = px[y1 * size + x0];
        int c11 = px[y1 * size + x1];

        float w00 = (1f - fx) * (1f - fy);
        float w10 = fx * (1f - fy);
        float w01 = (1f - fx) * fy;
        float w11 = fx * fy;

        int a = Math.round(((c00 >>> 24) & 0xFF) * w00 + ((c10 >>> 24) & 0xFF) * w10
                + ((c01 >>> 24) & 0xFF) * w01 + ((c11 >>> 24) & 0xFF) * w11);
        int r = Math.round(((c00 >> 16) & 0xFF) * w00 + ((c10 >> 16) & 0xFF) * w10
                + ((c01 >> 16) & 0xFF) * w01 + ((c11 >> 16) & 0xFF) * w11);
        int g = Math.round(((c00 >> 8) & 0xFF) * w00 + ((c10 >> 8) & 0xFF) * w10
                + ((c01 >> 8) & 0xFF) * w01 + ((c11 >> 8) & 0xFF) * w11);
        int b = Math.round((c00 & 0xFF) * w00 + (c10 & 0xFF) * w10
                + (c01 & 0xFF) * w01 + (c11 & 0xFF) * w11);

        return ((a & 0xFF) << 24) | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
    }

    private static int nextSeed(int s) {
        s ^= (s << 13);
        s ^= (s >>> 17);
        s ^= (s << 5);
        return s == 0 ? 0x1234567 : s;
    }

    private static float nextPhase(int s) {
        return ((s & 0xFFFF) / 65535f) * TWO_PI;
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        float t = clampf((x - edge0) / (edge1 - edge0), 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static float clampf(float v, float min, float max) {
        return v < min ? min : (v > max ? max : v);
    }

    private static int packARGB(float a, float r, float g, float b) {
        int ia = Math.round(clampf(a, 0f, 1f) * 255f);
        int ir = Math.round(clampf(r, 0f, 1f) * 255f);
        int ig = Math.round(clampf(g, 0f, 1f) * 255f);
        int ib = Math.round(clampf(b, 0f, 1f) * 255f);
        return (ia << 24) | (ir << 16) | (ig << 8) | ib;
    }
}
