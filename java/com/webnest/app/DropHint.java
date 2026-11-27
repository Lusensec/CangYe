package com.webnest.app;

/**
 * 拖拽落点判定：决定松手后插到目标行的<b>前面</b>还是<b>后面</b>。
 *
 * <p>只用一段比例值做判断，不依赖任何 Android 类，便于在普通 JVM 上跑单测。
 *
 * <p>关键在于<b>迟滞</b>（hysteresis）：单条中线判定时，手指在 50% 附近轻微抖动就会让
 * 结果在「前 / 后」之间反复翻转，指示线来回跳、松手位置全凭运气。这里把单一阈值拆成
 * 上下两条：已经处于「后」的状态要退到 40% 以下才回到「前」，已经处于「前」的状态
 * 要越过 60% 才切到「后」。中间 40%~60% 是一条保持带，进入后维持原判，手感稳定。
 *
 * <p>目标行切换时迟滞不生效，直接按中线判定，否则从上一行带过来的状态会造成错判。
 */
public final class DropHint {

    /** 保持带宽：距中线的上下各 10%。 */
    public static final float HYSTERESIS = 0.10f;

    private DropHint() {
    }

    /**
     * @param ratio   手指在目标行内的纵向比例，0=行顶，1=行底
     * @param keeping 当前目标行与上一次判定的目标行是否为同一行
     * @param wasAfter 上一次对该行的判定（仅 keeping 为 true 时有意义）
     * @return true 表示插到该行之后
     */
    public static boolean isAfter(float ratio, boolean keeping, boolean wasAfter) {
        if (!keeping) return ratio > 0.5f;
        if (wasAfter) return ratio > 0.5f - HYSTERESIS;
        return ratio > 0.5f + HYSTERESIS;
    }

    /** 手指位置在行内的纵向比例，行高为 0 时按中线处理。 */
    public static float ratioInRow(float y, float rowTop, float rowHeight) {
        if (rowHeight <= 0f) return 0.5f;
        float r = (y - rowTop) / rowHeight;
        if (r < 0f) return 0f;
        if (r > 1f) return 1f;
        return r;
    }
}
