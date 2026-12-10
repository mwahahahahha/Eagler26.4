#ifndef MINECRAFT_OIT_SAMPLE_GLSL
#define MINECRAFT_OIT_SAMPLE_GLSL

layout (input_attachment_index = 2) uniform subpassInput Bins0;
#if OIT_TRANSMITTANCE_TARGET_COUNT > 1
layout (input_attachment_index = 3) uniform subpassInput Bins1;
#endif
#if OIT_TRANSMITTANCE_TARGET_COUNT > 2
layout (input_attachment_index = 4) uniform subpassInput Bins2;
#endif
#if OIT_TRANSMITTANCE_TARGET_COUNT > 3
layout (input_attachment_index = 5) uniform subpassInput Bins3;
#endif

// GLSL ES 3.00 rejects any constant index that is not provably inside the
// declared size, and it does not accept an array sized by a macro that the
// browser preprocessor cannot fold. The game always uses 8 depth bins, so the
// size is fixed here and every index below is a literal.
#define OIT_BIN_COUNT 8

float sampleAbsorbance(float bins[OIT_BIN_COUNT], float originalDepth, float currentAbsorbance) {
    float totalAbsorbance = bins[OIT_BIN_COUNT - 1];
    if (totalAbsorbance == 0.0) {
        return 0.0;
    }

    float depthMeasuredInBins = originalDepth * float(OIT_BIN_COUNT - 1);
    float depthWithinBin = fract(depthMeasuredInBins);

    int indexB = clamp(int(floor(depthMeasuredInBins)), 0, OIT_BIN_COUNT - 1);
    bool shouldSampleA = indexB >= 1;
    int indexA = shouldSampleA ? (indexB - 1) : indexB;

    // B is the sample at the depth bin that the fragment is in, and A is the sample at the depth bin just before it.
    float sampleB = bins[indexB] - currentAbsorbance * (1.0 - depthWithinBin);
    float sampleA = shouldSampleA ? bins[indexA] : 0.0;

    float lerpAlpha = depthMeasuredInBins >= float(OIT_BIN_COUNT) ? 1.0 : depthWithinBin;

    return mix(sampleA, sampleB, lerpAlpha);
}

float sampleTransmittance(float depth, float currentTransmittance) {
    vec4 target0 = subpassLoad(Bins0);
#if OIT_TRANSMITTANCE_TARGET_COUNT > 1
    vec4 target1 = subpassLoad(Bins1);
#else
    vec4 target1 = vec4(0.0);
#endif
    float bins[OIT_BIN_COUNT];
    bins[0] = target0.x;
    bins[1] = target0.y;
    bins[2] = target0.z;
    bins[3] = target0.w;
    bins[4] = target1.x;
    bins[5] = target1.y;
    bins[6] = target1.z;
    bins[7] = target1.w;
    return toTransmittance(sampleAbsorbance(bins, depth, toAbsorbance(currentTransmittance)));
}

#ifdef OIT_ACCUMULATE
vec4 sampleColorForAccumulation(vec4 color, float deviceDepth) {
    #ifdef OIT_ADDITIVE
    float transmittance = 1.0;
    float accumAlpha = 0.0;
    #else
    float transmittance = 1.0 - color.a;
    float accumAlpha = color.a;
    #endif
    #ifdef RENDERPEARL_EXPLICIT_DEPTH_INVARIANCE
    gl_FragDepth = deviceDepth;
    #endif
    float sampledTransmittance = sampleTransmittance(normalizeDepth(deviceDepth), transmittance);
    return vec4(color.rgb * color.a, accumAlpha) * sampledTransmittance;
}

vec4 sampleColorForAccumulation(vec4 color) {
    return sampleColorForAccumulation(color, gl_FragCoord.z);
}
#endif

#endif
