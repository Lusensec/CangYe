package com.webnest.app;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.widget.HorizontalScrollView;

/**
 * 只在手指明确横向拖动时才接管手势的横向滚动容器。
 * 原生 HorizontalScrollView 对轻微横向抖动也会拦截，导致内部 WebView 的竖向滑动被打断（断触）。
 */
public class PanScrollView extends HorizontalScrollView {

    private float downX;
    private float downY;
    private final int touchSlop;

    public PanScrollView(Context context) {
        this(context, null);
    }

    public PanScrollView(Context context, AttributeSet attrs) {
        super(context, attrs);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = ev.getX();
                downY = ev.getY();
                break;
            case MotionEvent.ACTION_MOVE:
                float dx = Math.abs(ev.getX() - downX);
                float dy = Math.abs(ev.getY() - downY);
                if (dx > touchSlop && dx > dy * 2) {
                    // 确认是横向拖动，开始接管
                    return true;
                }
                return false;
            default:
                break;
        }
        return super.onInterceptTouchEvent(ev);
    }
}
