package rtg.compat;

import java.lang.reflect.Method;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.minecraftforge.common.ForgeVersion;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.ModContainer;

import rtg.api.util.Logger;


/**
 * RTGP-SkyRailway —— 运行环境闸门。
 *
 * <p>支持范围（与 README / Release 首屏的「支持的版本」一致）：
 * <ul>
 *   <li><b>Outlands</b> 2026-11-11 及以后（构建号形如 {@code 2026.12.14-1}，取日期部分比较）</li>
 *   <li><b>Cleanroom</b> 0.3.0 - 0.6.13</li>
 * </ul>
 *
 * <p><b>Cleanroom 0.7.0 及以后</b>：<b>无法启用此 mod</b>。不注册世界类型、不注册事件、不读配置，
 * 只在日志里打 4 行说明，游戏照常运行，<b>不会崩</b>。
 *
 * <p>两种加载器都不是（原版 Forge 1.12.2 等）时，按原行为放行。
 *
 * <p>为什么用反射：Outlands 的 {@code net.minecraftforge.common.LoaderVersion} 和
 * Cleanroom 的 {@code com.cleanroommc.common.CleanroomVersion} 都只存在于各自的加载器里，
 * 编译期不能直接引用，否则在另一方直接 NoClassDefFoundError。
 */
public final class LoaderGate {

    /** Outlands 构建号里的日期门槛（含）。 */
    private static final int OUTLANDS_MIN_DATE = 20261111; // 2026-11-11
    public static final String OUTLANDS_MIN_TEXT = "2026-11-11";

    /** Cleanroom 支持区间 [0.3.0, 0.6.13]。 */
    private static final int[] CLEANROOM_MIN = {0, 3, 0};
    private static final int[] CLEANROOM_MAX = {0, 6, 13};
    public static final String CLEANROOM_MIN_TEXT = "0.3.0";
    public static final String CLEANROOM_MAX_TEXT = "0.6.13";

    private static final Pattern DATE_PATTERN = Pattern.compile("^(\\d{4})[.\\-](\\d{1,2})[.\\-](\\d{1,2})");
    private static final Pattern TRIPLE_PATTERN = Pattern.compile("^(\\d+)(?:\\.(\\d+))?(?:\\.(\\d+))?");

    public enum Kind {
        OUTLANDS,
        CLEANROOM,
        FORGE
    }

    public static final class Info {

        public final Kind kind;
        /** 加载器自己报出来的版本串，原样保留（Outlands 是构建号，Cleanroom 是 SemVer）。 */
        public final String version;
        public final boolean supported;

        Info(final Kind kind, final String version, final boolean supported) {
            this.kind = kind;
            this.version = version;
            this.supported = supported;
        }

        public String describe() {
            switch (kind) {
                case OUTLANDS:
                    return "Outlands " + version;
                case CLEANROOM:
                    return "Cleanroom " + version;
                default:
                    return "Forge " + version;
            }
        }
    }

    private static Info info;

    private LoaderGate() {
    }

    /** 检测一次，之后走缓存。 */
    public static synchronized Info info() {
        if (info == null) {
            info = detect();
        }
        return info;
    }

    /** 当前环境是否在支持范围内。false 时无法启用此 mod。 */
    public static boolean isSupported() {
        return info().supported;
    }

    /**
     * 无法启用时的说明。**固定 4 行**（每行中英各一遍），不要增删。
     */
    public static void logUnsupported() {
        final Info i = info();

        Logger.warn("RTGP-SkyRailway 无法启用：{} 不在支持范围内。 / RTGP-SkyRailway cannot be enabled: {} is not supported.",
                i.describe(), i.describe());

        Logger.warn("支持的版本：Outlands {} 及以后、Cleanroom {} - {}。 / Supported: Outlands {} or newer, Cleanroom {} - {}.",
                OUTLANDS_MIN_TEXT, CLEANROOM_MIN_TEXT, CLEANROOM_MAX_TEXT,
                OUTLANDS_MIN_TEXT, CLEANROOM_MIN_TEXT, CLEANROOM_MAX_TEXT);

        Logger.warn("本模组不注册世界类型、不读配置、不订阅事件，没有改动任何东西。 / The mod registers no world type, loads no config and hooks no event; nothing was changed.");

        Logger.warn("游戏会照常运行，这不是崩溃。 / The game keeps running normally - this is not a crash.");
    }

    private static Info detect() {

        // 1) Outlands：net.minecraftforge.common.LoaderVersion（构建号形如 2026.12.14-1）
        final String outlands = firstNonNull(
                staticString("net.minecraftforge.common.LoaderVersion", "getBuildVersion"),
                modVersion("outlands"));
        if (outlands != null) {
            return new Info(Kind.OUTLANDS, outlands, outlandsSupported(outlands));
        }

        // 2) Cleanroom：com.cleanroommc.common.CleanroomVersion（0.6.13 / 0.7.20-alpha ...）
        final String cleanroom = firstNonNull(
                staticString("com.cleanroommc.common.CleanroomVersion", "getVersion"),
                modVersion("cleanroom"));
        if (cleanroom != null) {
            return new Info(Kind.CLEANROOM, cleanroom, cleanroomSupported(cleanroom));
        }

        // 3) 其它（原版 Forge 1.12.2）：按原行为放行
        return new Info(Kind.FORGE, ForgeVersion.getVersion(), true);
    }

    private static boolean outlandsSupported(final String buildVersion) {
        final Matcher matcher = DATE_PATTERN.matcher(buildVersion.trim());
        if (!matcher.find()) {
            // 读不出来就别误伤
            return true;
        }
        try {
            final int date = Integer.parseInt(matcher.group(1)) * 10000
                    + Integer.parseInt(matcher.group(2)) * 100
                    + Integer.parseInt(matcher.group(3));
            return date >= OUTLANDS_MIN_DATE;
        } catch (NumberFormatException ignored) {
            return true;
        }
    }

    private static boolean cleanroomSupported(final String version) {
        final Matcher matcher = TRIPLE_PATTERN.matcher(version.trim());
        if (!matcher.find()) {
            return true;
        }
        try {
            final int[] v = {
                    Integer.parseInt(matcher.group(1)),
                    matcher.group(2) == null ? 0 : Integer.parseInt(matcher.group(2)),
                    matcher.group(3) == null ? 0 : Integer.parseInt(matcher.group(3))
            };
            return compare(v, CLEANROOM_MIN) >= 0 && compare(v, CLEANROOM_MAX) <= 0;
        } catch (NumberFormatException ignored) {
            return true;
        }
    }

    private static int compare(final int[] a, final int[] b) {
        for (int i = 0; i < 3; i++) {
            if (a[i] != b[i]) {
                return a[i] < b[i] ? -1 : 1;
            }
        }
        return 0;
    }

    private static String staticString(final String className, final String methodName) {
        try {
            final Class<?> type = Class.forName(className, false, LoaderGate.class.getClassLoader());
            final Method method = type.getMethod(methodName);
            final Object value = method.invoke(null);
            return value instanceof String ? (String) value : null;
        } catch (Exception | LinkageError ignored) {
            return null;
        }
    }

    private static String modVersion(final String modId) {
        try {
            final ModContainer container = Loader.instance().getIndexedModList().get(modId);
            return container == null ? null : container.getVersion();
        } catch (Exception | LinkageError ignored) {
            return null;
        }
    }

    private static String firstNonNull(final String a, final String b) {
        return a != null ? a : b;
    }
}
