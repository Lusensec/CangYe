package com.webnest.app;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.view.View;
import android.view.Window;

/**
 * 外观主题：跟随系统 / 强制浅色 / 强制深色。
 *
 * 实现思路——颜色和样式全部放在 res/values（浅色）与 res/values-night（深色）两套限定符里，
 * 强制模式时用 createConfigurationContext() 覆写 uiMode，Android 的资源匹配机制会自己去挑
 * 对应的那套色板和 style，UI 代码里不需要写任何 if (isDark) 分支。
 */
public final class ThemeHelper {

    public static final String PREFS = "webnest";
    public static final String KEY = "theme_mode";

    public static final String SYSTEM = "system";
    public static final String LIGHT = "light";
    public static final String DARK = "dark";

    public static final String[] LABELS = {"跟随系统", "浅色", "深色"};
    private static final String[] VALUES = {SYSTEM, LIGHT, DARK};

    private ThemeHelper() {
    }

    public static String mode(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String m = sp.getString(KEY, SYSTEM);
        if (LIGHT.equals(m) || DARK.equals(m)) return m;
        return SYSTEM;
    }

    public static void setMode(Context ctx, String mode) {
        if (mode == null) return;
        if (LIGHT.equals(mode) || DARK.equals(mode) || SYSTEM.equals(mode)) {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit().putString(KEY, mode).apply();
        }
    }

    /** 供弹窗使用的下标 ↔ 模式值转换。 */
    public static int indexOf(String mode) {
        for (int i = 0; i < VALUES.length; i++) {
            if (VALUES[i].equals(mode)) return i;
        }
        return 0;
    }

    public static String valueAt(int index) {
        if (index < 0 || index >= VALUES.length) return SYSTEM;
        return VALUES[index];
    }

    /** 当前是否深色外观（跟随系统时读系统 uiMode）。 */
    public static boolean isDark(Context ctx) {
        String m = mode(ctx);
        if (DARK.equals(m)) return true;
        if (LIGHT.equals(m)) return false;
        int ui = ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return ui == Configuration.UI_MODE_NIGHT_YES;
    }

    /**
     * 把强制浅色/深色注入 Context，让 values-night 限定符按用户选择生效。
     * 必须在 Activity.attachBaseContext() 里调用，之后还要在 onCreate 里
     * setTheme(R.style.AppTheme) 重新解析一次样式，否则拿到的仍是清单里的默认主题。
     */
    public static Context wrap(Context base) {
        String m = mode(base);
        if (SYSTEM.equals(m)) return base;
        Configuration cfg = new Configuration(base.getResources().getConfiguration());
        int night = DARK.equals(m) ? Configuration.UI_MODE_NIGHT_YES
                : Configuration.UI_MODE_NIGHT_NO;
        cfg.uiMode = (cfg.uiMode & ~Configuration.UI_MODE_NIGHT_MASK) | night;
        return base.createConfigurationContext(cfg);
    }

    /** 状态栏 / 导航栏：浅色主题下用深色图标，深色主题下用浅色图标。 */
    public static void applySystemBars(Activity activity) {
        Window window = activity.getWindow();
        if (window == null) return;
        View decor = window.getDecorView();
        if (decor == null) return;

        int flags = decor.getSystemUiVisibility();
        if (isDark(activity)) {
            flags &= ~(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                    | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        } else {
            flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                    | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        }
        decor.setSystemUiVisibility(flags);

        int barColor = activity.getColor(R.color.bg);
        window.setStatusBarColor(barColor);
        window.setNavigationBarColor(barColor);
    }
}
