package com.liquidglass.launcher.engine;

/**
 * Pure Java 3D optical liquid-glass pixel shader kernel.
 * Zero Android framework imports so it runs identically on Android 8-17
 * AND on desktop JVM for visual verification.
 *
 * Models:
 *  - Organic harmonic molten wavy crystal outer bezel (unique per app seed)
 *  - 3D heightfield meniscus + secondary glass fold ridge + surface normals (nx, ny, nz)
 *  - Snell's-law RGB chromatic refraction of the icon's own angular edge color ring
 *  - Fresnel grazing-angle reflectivity & dark refractive absorption rim
 *  - Multi-light Blinn-Phong specular ribbons + micro sparkle glints
 *  - Convex spherical dome inner lens with bevel groove & soft crescent gloss
 *  - Colored subsurface caustic glow + soft drop contact shadow underneath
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
        public float rimIntensity = 0.88f;     // 0..1
        public float causticStrength = 0.85f;  // 0..1
        public float domeGloss = 0.80f;        // 0..1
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

    /**
     * Renders a full liquid glass crystal icon from a square ARGB_8888 source icon
     * (already filled cleanly inside a circle/square, size x size).
     */
    public static Output render(int[] srcPixels, int size, Params p) {
        int[] dst = new int[size * size];

        final float cx = size * 0.50f;
        final float cy = size * 0.478f;
        final float domeR = size * 0.304f;
        final float baseOuterR = size * (p.bevelStyle == BEVEL_CRYSTAL_BUBBLE ? 0.402f : 0.408f);

        // Build deterministic organic wavy outer radius LUT
        final float[] outerLUT = new float[LUT_SIZE];
        final float[] lobeHeightLUT = new float[LUT_SIZE];
        buildContourLUT(outerLUT, lobeHeightLUT, baseOuterR, size, p.seed, p.bevelStyle);

        // Sample angular edge colors around inner icon dome (so Instagram refracts pink/orange,
        // Google refracts 4 colors, WhatsApp refracts green, etc.!)
        final float[] ringR = new float[RING_SAMPLES];
        final float[] ringG = new float[RING_SAMPLES];
        final float[] ringB = new float[RING_SAMPLES];
        int[] domOut = extractColorProfile(srcPixels, size, cx, cy, domeR, ringR, ringG, ringB);
        int domColor = domOut[0];
        int accentColor = domOut[1];

        final float domRf = ((domColor >> 16) & 0xFF) / 255f;
        final float domGf = ((domColor >> 8) & 0xFF) / 255f;
        final float domBf = (domColor & 0xFF) / 255f;

        final float tintRf = ((p.tintColor >> 16) & 0xFF) / 255f;
        final float tintGf = ((p.tintColor >> 8) & 0xFF) / 255f;
        final float tintBf = (p.tintColor & 0xFF) / 255f;
        final float tintAmt = clampf(p.tintAmount, 0f, 0.38f);

        // Lighting vectors (normalized)
        // Key studio light: upper-left front
        final float lx1 = -0.52f, ly1 = -0.68f, lz1 = 0.517f;
        // Cool secondary studio bounce: right-lower rim
        final float lx2 = 0.64f, ly2 = 0.60f, lz2 = 0.480f;
        // Crisp top-right rim spark light
        final float lx3 = 0.48f, ly3 = -0.78f, lz3 = 0.402f;

        // Half-vectors with camera (0, 0, 1)
        float h1x = lx1, h1y = ly1, h1z = lz1 + 1f;
        float h1l = (float) Math.sqrt(h1x * h1x + h1y * h1y + h1z * h1z);
        h1x /= h1l; h1y /= h1l; h1z /= h1l;

        float h2x = lx2, h2y = ly2, h2z = lz2 + 1f;
        float h2l = (float) Math.sqrt(h2x * h2x + h2y * h2y + h2z * h2z);
        h2x /= h2l; h2y /= h2l; h2z /= h2l;

        float h3x = lx3, h3y = ly3, h3z = lz3 + 1f;
        float h3l = (float) Math.sqrt(h3x * h3x + h3y * h3y + h3z * h3z);
        h3x /= h3l; h3y /= h3l; h3z /= h3l;

        final float rimBoost = 0.42f + 0.72f * clampf(p.rimIntensity, 0f, 1f);
        final float causticAmt = clampf(p.causticStrength, 0f, 1f);
        final float glossAmt = clampf(p.domeGloss, 0f, 1f);
        final float invDomeR = 1f / domeR;
        final float aaWidth = Math.max(1.0f, size * 0.0085f);
        final float shadowShiftY = size * 0.052f;
        final float causticShiftY = size * 0.068f;
        final float shadowRadius = baseOuterR * 1.12f;

        // Seeded phase for subtle internal caustics
        final float seedPhase = ((p.seed & 0xFFFF) / 65535f) * TWO_PI;

        for (int py = 0; py < size; py++) {
            float dy = py + 0.5f - cy;
            float dyShadow = py + 0.5f - (cy + shadowShiftY);
            float dyCaustic = py + 0.5f - (cy + causticShiftY);

            int rowOff = py * size;
            for (int px = 0; px < size; px++) {
                float dx = px + 0.5f - cx;
                float r2 = dx * dx + dy * dy;
                float r = (float) Math.sqrt(r2);
                float angle = (float) Math.atan2(dy, dx);
                if (angle < 0f) angle += TWO_PI;

                float normAngle = angle / TWO_PI;
                float outerR = sampleLUT(outerLUT, normAngle);
                float outerSlope = sampleLUTSlope(outerLUT, normAngle, size);
                float shellWidth = Math.max(1f, outerR - domeR);

                // Background shadow + focused colored caustic pool (underneath crystal glass)
                float sDist = (float) Math.sqrt(dx * dx + dyShadow * dyShadow * 1.22f);
                float contactShadow = 0f;
                if (sDist < shadowRadius * 1.15f) {
                    float st = sDist / (shadowRadius * 1.08f);
                    float raw = clampf(1f - st, 0f, 1f);
                    contactShadow = raw * raw * raw * 0.34f;
                    if (r >= outerR * 0.86f && dy > 0f) {
                        float dLip = (r - outerR * 1.02f) / (size * 0.038f);
                        float lip = (float) Math.exp(-dLip * dLip);
                        contactShadow += lip * 0.20f * (dy / Math.max(1f, r));
                    }
                }

                // Luminous colored caustic light focused onto surface beneath crystal ring
                float cDist = (float) Math.sqrt(dx * dx + dyCaustic * dyCaustic * 1.12f);
                float causticAlpha = 0f;
                float cR = domRf, cG = domGf, cB = domBf;
                if (causticAmt > 0.01f && cDist < shadowRadius * 1.20f) {
                    float ct = clampf(1f - cDist / (shadowRadius * 1.12f), 0f, 1f);
                    float dirBias = clampf(0.32f + 0.88f * (dy / Math.max(1f, r)), 0f, 1.2f);
                    float dRing = (r - outerR * 1.055f) / (size * 0.056f);
                    float ringPeak = (float) Math.exp(-dRing * dRing);
                    float focusArc = 0.72f + 0.28f * (float) Math.sin(angle * 7f + seedPhase);
                    causticAlpha = (ct * ct * 0.16f + ringPeak * 0.42f * focusArc) * dirBias * causticAmt;

                    int ri = ((int) (normAngle * RING_SAMPLES)) % RING_SAMPLES;
                    cR = lerp(domRf, ringR[ri], 0.76f);
                    cG = lerp(domGf, ringG[ri], 0.76f);
                    cB = lerp(domBf, ringB[ri], 0.76f);
                    float maxC = Math.max(cR, Math.max(cG, cB));
                    if (maxC > 0.04f) {
                        float boost = Math.min(1.55f, 1.0f / maxC);
                        cR = clampf(cR * boost, 0f, 1f);
                        cG = clampf(cG * boost, 0f, 1f);
                        cB = clampf(cB * boost, 0f, 1f);
                    }
                }

                // Compose shadow & caustic base pixel
                float bgA = clampf(contactShadow + causticAlpha * 0.48f, 0f, 0.88f);
                float bgR = 0f, bgG = 0f, bgB = 0f;
                if (bgA > 0.001f) {
                    float shW = contactShadow * 0.03f;
                    float caW = causticAlpha * 1.15f;
                    bgR = clampf((shW + cR * caW) / (contactShadow + caW + 0.001f), 0f, 1f);
                    bgG = clampf((shW + cG * caW) / (contactShadow + caW + 0.001f), 0f, 1f);
                    bgB = clampf((shW + cB * caW) / (contactShadow + caW + 0.001f), 0f, 1f);
                }

                // Outside outer crystal edge (with anti-aliasing)
                float distToOuter = outerR - r;
                if (distToOuter <= -aaWidth) {
                    dst[rowOff + px] = packARGB(bgA, bgR, bgG, bgB);
                    continue;
                }

                float outerCov = smoothstep(-aaWidth, aaWidth, distToOuter);

                // Unit radial & tangential vectors
                float rx = r > 0.001f ? dx / r : 1f;
                float ry = r > 0.001f ? dy / r : 0f;
                float tx = -ry, ty = rx;

                float fR, fG, fB, fA;

                if (r < domeR - aaWidth) {
                    // ======== INNER 3D GLOSSY CONVEX DOME ========
                    float u = r * invDomeR; // 0..1
                    // Subtle convex glass lens barrel magnification near rim
                    float lensU = u * (1f - 0.06f * u * u);
                    float sx = cx + rx * lensU * domeR;
                    float sy = cy + ry * lensU * domeR;
                    int iconCol = sampleBilinear(srcPixels, size, sx, sy);

                    float iA = ((iconCol >>> 24) & 0xFF) / 255f;
                    float iR = ((iconCol >> 16) & 0xFF) / 255f;
                    float iG = ((iconCol >> 8) & 0xFF) / 255f;
                    float iB = (iconCol & 0xFF) / 255f;

                    if (iA < 0.99f) {
                        float fillShade = 0.85f + 0.25f * (1f - u);
                        iR = lerp(domRf * fillShade, iR, iA);
                        iG = lerp(domGf * fillShade, iG, iA);
                        iB = lerp(domBf * fillShade, iB, iA);
                    }

                    // Spherical dome normal
                    float nz = (float) Math.sqrt(Math.max(0.08f, 1f - 0.72f * u * u));
                    float nx = rx * u * 0.85f;
                    float ny = ry * u * 0.85f;

                    // Crisp 3D dome depth shading (minimal center washout, rich rim curvature!)
                    float ndl1 = Math.max(0f, nx * lx1 + ny * ly1 + nz * lz1);
                    float shade = 0.94f + 0.12f * ndl1 - 0.20f * (u * u * u);

                    // Sleek curved crescent studio reflection near upper edge (not a fuzzy dot!)
                    float dBandTop = (u - 0.83f) / 0.10f;
                    float curvedTopBand = (float) Math.exp(-dBandTop * dBandTop)
                            * clampf((-ry * 0.88f - rx * 0.35f) * 1.15f, 0f, 1f);
                    float softUpperWash = smoothstep(0.15f, 0.95f, -ny) * smoothstep(0.1f, 0.85f, u) * 0.08f;
                    float tinyRimSpark = (float) Math.pow(Math.max(0f, -rx * 0.65f - ry * 0.76f), 14f)
                            * smoothstep(0.84f, 0.96f, u) * 0.36f;

                    // Bottom inner caustic bounce light
                    float botBounce = (u * u * u * u) * Math.max(0f, ry * 0.88f + 0.12f) * 0.26f * causticAmt;

                    // Crisp deep bevel crease where dome meets outer clear crystal bezel
                    float crease = smoothstep(0.86f, 1.0f, u) * 0.30f * rimBoost;

                    float totalGloss = (curvedTopBand * 0.34f + softUpperWash + tinyRimSpark) * glossAmt;
                    fR = iR * shade + totalGloss + botBounce * (0.35f + 0.65f * domRf);
                    fG = iG * shade + totalGloss + botBounce * (0.35f + 0.65f * domGf);
                    fB = iB * shade + totalGloss * 1.04f + botBounce * (0.35f + 0.65f * domBf);

                    fR *= (1f - crease);
                    fG *= (1f - crease);
                    fB *= (1f - crease);

                    if (tintAmt > 0.01f) {
                        fR = lerp(fR, tintRf, tintAmt * 0.22f);
                        fG = lerp(fG, tintGf, tintAmt * 0.22f);
                        fB = lerp(fB, tintBf, tintAmt * 0.22f);
                    }
                    fA = 1.0f;

                } else {
                    // ======== OUTER WAVY MOLTEN LIQUID GLASS BEZEL ========
                    float t = clampf((r - domeR) / shellWidth, 0f, 1f); // 0=dome edge, 1=outer glass lip

                    // Sculpted double-ridged molten crystal wall profile dz/dt
                    float arch = (float) Math.cos(t * PI);
                    float doubleRidge = (float) Math.sin(t * PI * 3.1f) * 0.56f;
                    float outerLipSteep = (t > 0.70f) ? -((t - 0.70f) / 0.30f) * 1.38f : 0f;
                    float innerLipSteep = (t < 0.18f) ? ((0.18f - t) / 0.18f) * 1.05f : 0f;

                    float radialSlope = -(arch * 1.24f + doubleRidge + outerLipSteep + innerLipSteep);
                    float angPerturb = outerSlope * (0.60f + 1.35f * t);
                    float foldWave = (float) Math.sin(angle * 7f + seedPhase + t * 3.2f) * 0.26f;

                    float nx = rx * radialSlope + tx * (angPerturb + foldWave);
                    float ny = ry * radialSlope + ty * (angPerturb + foldWave);
                    float nz = 0.80f;
                    float nLen = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
                    nx /= nLen; ny /= nLen; nz /= nLen;

                    // Fresnel effect (grazing angles become reflective crystal mirrors!)
                    float oneMinusNz = 1f - Math.max(0f, nz);
                    float o2 = oneMinusNz * oneMinusNz;
                    float fresnel = 0.06f + 0.94f * o2 * oneMinusNz;

                    // Snell's-law chromatic RGB refraction of icon's own angular edge color!
                    float refractShift = (0.048f * nx + 0.016f * (float) Math.sin(angle * 6f + seedPhase));
                    float dispSpread = 0.026f * (0.35f + 0.90f * t) * rimBoost;

                    float refR = sampleRing(ringR, normAngle + refractShift - dispSpread);
                    float refG = sampleRing(ringG, normAngle + refractShift);
                    float refB = sampleRing(ringB, normAngle + refractShift + dispSpread);

                    // Saturate refracted glass color so colored caustic fire really shines!
                    float rMx = Math.max(refR, Math.max(refG, refB));
                    float rMn = Math.min(refR, Math.min(refG, refB));
                    if (rMx - rMn > 0.04f) {
                        float rMid = (rMx + rMn) * 0.5f;
                        refR = clampf(rMid + (refR - rMid) * 1.42f, 0f, 1f);
                        refG = clampf(rMid + (refG - rMid) * 1.42f, 0f, 1f);
                        refB = clampf(rMid + (refB - rMid) * 1.42f, 0f, 1f);
                    }

                    // Transmit vivid color along inner glass wall & outer refractive lip,
                    // keeping middle zone crisp clear crystal!
                    float dIn = (t - 0.14f) / 0.18f;
                    float innerColorBand = (float) Math.exp(-dIn * dIn);
                    float dOut = (t - 0.81f) / 0.15f;
                    float outerColorCaustic = (float) Math.exp(-dOut * dOut);
                    float colorTrans = clampf((0.18f + 0.78f * innerColorBand + 0.78f * outerColorCaustic)
                            * (0.45f + 0.58f * causticAmt), 0f, 1f);

                    float glassBaseR = 0.92f, glassBaseG = 0.95f, glassBaseB = 1.00f;
                    if (tintAmt > 0.01f) {
                        glassBaseR = lerp(glassBaseR, tintRf, tintAmt * 0.72f);
                        glassBaseG = lerp(glassBaseG, tintGf, tintAmt * 0.72f);
                        glassBaseB = lerp(glassBaseB, tintBf, tintAmt * 0.72f);
                    }

                    fR = lerp(glassBaseR, refR * 1.15f, colorTrans * 0.76f);
                    fG = lerp(glassBaseG, refG * 1.15f, colorTrans * 0.76f);
                    fB = lerp(glassBaseB, refB * 1.15f, colorTrans * 0.76f);

                    // Razor-sharp refractive dark glass edges & internal molten folds!
                    float darkOuterLip = smoothstep(0.77f, 0.985f, t) * (0.64f + 0.28f * (1f - Math.max(0f, -ny)));
                    float dInRing = (t - 0.055f) / 0.055f;
                    float darkInnerRing = (float) Math.exp(-dInRing * dInRing) * 0.60f;
                    float dMidFold = (t - 0.52f) / 0.072f;
                    float darkMidFold = (float) Math.exp(-dMidFold * dMidFold)
                            * (0.44f + 0.24f * Math.max(0f, (float) Math.cos(angle * 8f + seedPhase)));
                    float darkAbsorb = clampf((darkOuterLip + darkInnerRing + darkMidFold) * rimBoost * 0.88f, 0f, 0.90f);

                    float deepR = refR * 0.14f + 0.015f;
                    float deepG = refG * 0.14f + 0.020f;
                    float deepB = refB * 0.17f + 0.035f;
                    fR = lerp(fR, deepR, darkAbsorb);
                    fG = lerp(fG, deepG, darkAbsorb);
                    fB = lerp(fB, deepB, darkAbsorb);

                    // Chromatic prism fire at high-curvature molten ripples
                    float slopeEnergy = clampf(Math.abs(outerSlope) * 1.7f + outerColorCaustic * 0.45f, 0f, 1f);
                    float prism = slopeEnergy * fresnel * 0.34f * causticAmt;
                    fR += prism * (0.55f + 0.45f * (float) Math.sin(angle * 5f + seedPhase));
                    fG += prism * (0.55f + 0.45f * (float) Math.sin(angle * 5f + seedPhase + 2.1f));
                    fB += prism * (0.55f + 0.45f * (float) Math.sin(angle * 5f + seedPhase + 4.2f));

                    // Razor-sharp studio glass specular ribbons!
                    float hd1 = Math.max(0f, nx * h1x + ny * h1y + nz * h1z);
                    float hd2 = Math.max(0f, nx * h2x + ny * h2y + nz * h2z);
                    float hd3 = Math.max(0f, nx * h3x + ny * h3y + nz * h3z);

                    float spec1 = hd1 > 0.55f ? (float) Math.pow(hd1, 68f) : 0f;
                    float spec1Broad = hd1 > 0.25f ? (float) Math.pow(hd1, 14f) : 0f;
                    float spec2 = hd2 > 0.55f ? (float) Math.pow(hd2, 46f) : 0f;
                    float spec3 = hd3 > 0.58f ? (float) Math.pow(hd3, 82f) : 0f;

                    float dCrest = (t - 0.72f) / 0.048f;
                    float crestRibbon = (float) Math.exp(-dCrest * dCrest)
                            * (0.36f + 0.64f * Math.max(0f, -nx * 0.62f - ny * 0.65f + nz * 0.32f));
                    float dInRib = (t - 0.29f) / 0.048f;
                    float innerRibbon = (float) Math.exp(-dInRib * dInRib)
                            * (0.26f + 0.74f * Math.max(0f, nx * 0.48f + ny * 0.52f + 0.22f));

                    float specTotal = (spec1 * 1.85f + spec1Broad * 0.26f + spec2 * 1.05f
                            + spec3 * 1.35f + crestRibbon * 0.80f + innerRibbon * 0.55f) * rimBoost;

                    fR += specTotal;
                    fG += specTotal * 1.01f;
                    fB += specTotal * 1.03f;

                    // Crisp glass transparency: crystal-clear pockets between bold glossy ridges!
                    float bodyAlpha = 0.14f + 0.34f * innerColorBand + 0.52f * darkAbsorb
                            + 0.36f * fresnel + 0.62f * Math.min(1f, specTotal);
                    fA = clampf(bodyAlpha * (0.72f + 0.32f * rimBoost), 0.14f, 0.99f);

                    // Anti-aliased seam joining inner dome crease
                    if (r < domeR + aaWidth) {
                        float blend = smoothstep(domeR - aaWidth, domeR + aaWidth, r);
                        int iconCol = sampleBilinear(srcPixels, size, cx + rx * domeR * 0.942f, cy + ry * domeR * 0.942f);
                        float iR = ((iconCol >> 16) & 0xFF) / 255f * 0.68f;
                        float iG = ((iconCol >> 8) & 0xFF) / 255f * 0.68f;
                        float iB = (iconCol & 0xFF) / 255f * 0.68f;
                        fR = lerp(iR, fR, blend);
                        fG = lerp(iG, fG, blend);
                        fB = lerp(iB, fB, blend);
                        fA = lerp(1.0f, fA, blend);
                    }
                }

                // Composite crystal foreground over shadow+caustic pool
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
                                        int seed, int bevelStyle) {
        // Deterministic pseudo-random harmonics per app
        int s = seed;
        float p1 = nextPhase(s); s = nextSeed(s);
        float p2 = nextPhase(s); s = nextSeed(s);
        float p3 = nextPhase(s); s = nextSeed(s);
        float p4 = nextPhase(s); s = nextSeed(s);

        int k1 = 6 + (Math.abs(s) % 3); s = nextSeed(s);      // 6, 7, or 8 main lobes
        int k2 = 9 + (Math.abs(s) % 4); s = nextSeed(s);      // 9..12 secondary organic ripples
        int k3 = 13 + (Math.abs(s) % 4);                      // 13..16 crisp micro waves

        float maxAllowed = size * 0.466f;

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
                    delta = size * (0.022f * Math.signum(fac) * (float) Math.pow(Math.abs(fac), 0.72)
                            + 0.010f * (float) Math.sin(k2 * th + p2));
                    break;
                }
                case BEVEL_SOFT_LIQUID:
                    delta = size * (0.020f * (float) Math.sin(5 * th + p1)
                            + 0.011f * (float) Math.cos(7 * th + p2));
                    break;
                case BEVEL_WAVY_MOLTEN:
                default:
                    // Exact organic molten crystal ripple silhouette matching reference photo!
                    delta = size * (0.0205f * (float) Math.sin(k1 * th + p1)
                            + 0.0125f * (float) Math.cos(k2 * th + p2)
                            + 0.0068f * (float) Math.sin(k3 * th + p3)
                            + 0.0082f * (float) Math.sin(2 * th + p4));
                    break;
            }
            float rr = baseR + delta;
            if (rr > maxAllowed) rr = maxAllowed;
            if (rr < size * 0.362f) rr = size * 0.362f;
            outerLUT[i] = rr;
            heightLUT[i] = delta;
        }

        // Smooth contour gently (circular 3-tap blur) to avoid sharp kinks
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

        // Sample outer band of dome at each degree for exact per-angle caustic refraction!
        for (int i = 0; i < RING_SAMPLES; i++) {
            float th = (i / (float) RING_SAMPLES) * TWO_PI;
            float cos = (float) Math.cos(th), sin = (float) Math.sin(th);

            float cr = 0, cg = 0, cb = 0, cw = 0;
            for (int k = 0; k < 3; k++) {
                float rad = domeR * (0.76f + k * 0.09f);
                int col = sampleBilinear(src, size, cx + cos * rad, cy + sin * rad);
                int a = (col >>> 24) & 0xFF;
                if (a < 40) continue;
                float r = ((col >> 16) & 0xFF) / 255f;
                float g = ((col >> 8) & 0xFF) / 255f;
                float b = (col & 0xFF) / 255f;
                float w = a / 255f;
                cr += r * w; cg += g * w; cb += b * w; cw += w;
            }
            if (cw > 0.01f) {
                cr /= cw; cg /= cw; cb /= cw;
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

        // Also scan interior slightly so monochromatic dark icons with colored logos (TikTok/Netflix!) glow properly!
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

        // Smooth ring colors angularly so refraction transitions like liquid glass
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
            dR = lerp(dR, maxSatR, 0.72f);
            dG = lerp(dG, maxSatG, 0.72f);
            dB = lerp(dB, maxSatB, 0.72f);
        }

        // Inject vibrant interior accent faintly into very dark ring icons (e.g., Netflix/TikTok!)
        if (bestScore > 0.25f) {
            for (int i = 0; i < RING_SAMPLES; i++) {
                float lum = 0.299f * ringR[i] + 0.587f * ringG[i] + 0.114f * ringB[i];
                if (lum < 0.22f) {
                    float boost = (0.22f - lum) * 2.2f;
                    ringR[i] = lerp(ringR[i], maxSatR, clampf(boost * 0.65f, 0f, 0.65f));
                    ringG[i] = lerp(ringG[i], maxSatG, clampf(boost * 0.65f, 0f, 0.65f));
                    ringB[i] = lerp(ringB[i], maxSatB, clampf(boost * 0.65f, 0f, 0.65f));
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
