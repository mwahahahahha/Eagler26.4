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

float sampleAbsorbance(float bins[OIT_NUMBER_OF_DEPTH_BINS], float originalDepth, float currentAbsorbance) {
    float totalAbsorbance = bins[OIT_NUMBER_OF_DEPTH_BINS - 1];
    if (totalAbsorbance == 0.0) {
        return 0.0;
    }

    float depthMeasuredInBins = originalDepth * float(OIT_NUMBER_OF_DEPTH_BINS - 1);
    float depthWithinBin = fract(depthMeasuredInBins);

    int indexB = clamp(int(floor(depthMeasuredInBins)), 0, OIT_NUMBER_OF_DEPTH_BINS - 1);
    bool shouldSampleA = indexB >= 1;
    int indexA = shouldSampleA ? (indexB - 1) : indexB;

    // B is the sample at the depth bin that the fragment is in, and A is the sample at the depth bin just before it.
    float sampleB = bins[indexB] - currentAbsorbance * (1.0 - depthWithinBin);
    float sampleA = shouldSampleA ? bins[indexA] : 0.0;

    float lerpAlpha = depthMeasuredInBins >= float(OIT_NUMBER_OF_DEPTH_BINS) ? 1.0 : depthWithinBin;

    return mix(sampleA, sampleB, lerpAlpha);
}

float sampleTransmittance(float depth, float currentTransmittance) {
    float bins[OIT_NUMBER_OF_DEPTH_BINS];
    vec4 binsSamples[OIT_TRANSMITTANCE_TARGET_COUNT];
    binsSamples[0] = subpassLoad(Bins0);
    #if OIT_TRANSMITTANCE_TARGET_COUNT > 1
    binsSamples[1] = subpassLoad(Bins1);
    #endif
    #if OIT_TRANSMITTANCE_TARGET_COUNT > 2
    binsSamples[2] = subpassLoad(Bins2);
    #endif
    #if OIT_TRANSMITTANCE_TARGET_COUNT > 3
    binsSamples[3] = subpassLoad(Bins3);
    #endif
    // Explicit constant indices: ANGLE rejects the computed index i * 4 + j
    // with "array index out of range" even when the loop bounds are constant.
    bins[0] = binsSamples[0][0];
    bins[1] = binsSamples[0][1];
    bins[2] = binsSamples[0][2];
    bins[3] = binsSamples[0][3];
#if OIT_TRANSMITTANCE_TARGET_COUNT > 1
    bins[4] = binsSamples[1][0];
    bins[5] = binsSamples[1][1];
    bins[6] = binsSamples[1][2];
    bins[7] = binsSamples[1][3];
#endif
#if OIT_TRANSMITTANCE_TARGET_COUNT > 2
    bins[8] = binsSamples[2][0];
    bins[9] = binsSamples[2][1];
    bins[10] = binsSamples[2][2];
    bins[11] = binsSamples[2][3];
#endif
#if OIT_TRANSMITTANCE_TARGET_COUNT > 3
    bins[12] = binsSamples[3][0];
    bins[13] = binsSamples[3][1];
    bins[14] = binsSamples[3][2];
    bins[15] = binsSamples[3][3];
#endif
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
