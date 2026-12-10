#ifndef MINECRAFT_OIT_ADD_TRANSMITTANCE_GLSL
#define MINECRAFT_OIT_ADD_TRANSMITTANCE_GLSL

layout(location = 0) out vec4 bins[OIT_TRANSMITTANCE_TARGET_COUNT];

void addTransmittance(float transmittance, float deviceDepth) {
    float absorbance = toAbsorbance(transmittance);

    float depthBinIndexF = normalizeDepth(deviceDepth) * float(OIT_NUMBER_OF_DEPTH_BINS - 1);
    int depthBinIndex = int(floor(depthBinIndexF));

    float absorbanceInThisBin = absorbance * (1.0 - fract(depthBinIndexF));

    // GLSL ES 3.00 needs a constant index for an array of fragment outputs, so
    // each target is written with a literal index instead of a loop variable.
    for (int i = 0; i < 4; i++) {
        int outputDepthBinIndex = i;
        bins[0][i] = outputDepthBinIndex > depthBinIndex
        ? absorbance
        : (outputDepthBinIndex == depthBinIndex ? absorbanceInThisBin : 0.0);
    }
#if OIT_TRANSMITTANCE_TARGET_COUNT > 1
    for (int i = 0; i < 4; i++) {
        int outputDepthBinIndex = 4 + i;
        bins[1][i] = outputDepthBinIndex > depthBinIndex
        ? absorbance
        : (outputDepthBinIndex == depthBinIndex ? absorbanceInThisBin : 0.0);
    }
#endif
#if OIT_TRANSMITTANCE_TARGET_COUNT > 2
    for (int i = 0; i < 4; i++) {
        int outputDepthBinIndex = 8 + i;
        bins[2][i] = outputDepthBinIndex > depthBinIndex
        ? absorbance
        : (outputDepthBinIndex == depthBinIndex ? absorbanceInThisBin : 0.0);
    }
#endif
#if OIT_TRANSMITTANCE_TARGET_COUNT > 3
    for (int i = 0; i < 4; i++) {
        int outputDepthBinIndex = 12 + i;
        bins[3][i] = outputDepthBinIndex > depthBinIndex
        ? absorbance
        : (outputDepthBinIndex == depthBinIndex ? absorbanceInThisBin : 0.0);
    }
#endif
    #ifdef RENDERPEARL_EXPLICIT_DEPTH_INVARIANCE
    gl_FragDepth = deviceDepth;
    #endif
}

#endif
