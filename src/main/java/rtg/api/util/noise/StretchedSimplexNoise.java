package rtg.api.util.noise;

/**
 * RTGP-SkyRailway 0.5.9：把另一份 {@link SimplexNoise} 的输入坐标先除以固定倍数再采样。
 *
 * <p>采样频率整体变小 → 地形 / 湖泊 / 河流等噪声特征的波长变长（横向放大），
 * 振幅与噪声值域不变。只装在 RTGWorld 自己的噪声实例上，不改别的 mod。
 */
public final class StretchedSimplexNoise implements SimplexNoise {

    private final SimplexNoise delegate;
    private final float stretch;

    public StretchedSimplexNoise(final SimplexNoise delegate, final float stretch) {
        this.delegate = delegate;
        this.stretch = stretch;
    }

    @Override
    public float noise2f(final float x, final float y) {
        return delegate.noise2f(x / stretch, y / stretch);
    }

    @Override
    public float noise3f(final float x, final float y, final float z) {
        return delegate.noise3f(x / stretch, y / stretch, z / stretch);
    }

    @Override
    public double noise2d(final double x, final double y) {
        return delegate.noise2d(x / stretch, y / stretch);
    }

    @Override
    public double noise3d(final double x, final double y, final double z) {
        return delegate.noise3d(x / stretch, y / stretch, z / stretch);
    }

    @Override
    public void multiEval2D(final double x, final double y, final ISimplexData2D data) {
        delegate.multiEval2D(x / stretch, y / stretch, data);
    }
}
