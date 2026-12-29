package net.irisshaders.iris.api.v0;

/**
 * Compile only, never shipped: the two methods of Iris' public API the mod calls (see render/ShadowPass). At run time
 * the real interface comes from Iris.
 */
public interface IrisApi {
    static IrisApi getInstance() {
        throw new UnsupportedOperationException("compile only");
    }

    boolean isRenderingShadowPass();
}
