package com.webnest.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Bundle;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ImageButton;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.TextView;

public class WebActivity extends Activity {

    private static final int WM_REFRESH = 31;
    private static final int WM_COPY = 32;
    private static final int WM_EXTERNAL = 33;
    private static final int WM_SHARE = 34;
    private static final int WM_DESKTOP = 35;

    // 桌面模式固定 UA：Windows Chrome 120
    private static final String DESKTOP_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
            + "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 "
            + "Safari/537.36";
    // 桌面模式渲染宽度（dp）：锁到 1024dp，整版桌面布局可横向滚动查看
    private static final int DESKTOP_WIDTH_DP = 1024;

    private WebView web;
    private ProgressBar progress;
    private TextView title;
    private String url = "";
    private int lastNightMode;
    // 桌面模式开关：当前会话内有效，不持久化
    private boolean desktopMode = false;
    // 启动时记录的默认 UA（去掉 ; wv 后的那个），切回手机模式时还原
    private String defaultUa = "";

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(ThemeHelper.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // 系统在 attachBaseContext 之后才应用清单主题，此时资源已带覆写后的 uiMode；
        // 这里再显式设一次作为兜底（与清单同 id，通常是空操作）
        setTheme(R.style.AppTheme);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_web);
        ThemeHelper.applySystemBars(this);
        lastNightMode = getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK;

        url = getIntent().getStringExtra("url");
        if (url == null || url.isEmpty()) {
            finish();
            return;
        }
        String t = getIntent().getStringExtra("title");

        web = (WebView) findViewById(R.id.webView);
        progress = (ProgressBar) findViewById(R.id.progress);
        title = (TextView) findViewById(R.id.webTitle);
        title.setText(t == null || t.trim().isEmpty() ? Util.domain(url) : t.trim());

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setJavaScriptCanOpenWindowsAutomatically(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        String ua = s.getUserAgentString();
        if (ua != null && ua.contains("; wv")) {
            ua = ua.replace("; wv", "");
        }
        defaultUa = ua == null ? "" : ua;
        if (defaultUa.length() > 0) {
            s.setUserAgentString(defaultUa);
        }

        web.setBackgroundColor(getColor(R.color.bg));

        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(web, true);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri u = request.getUrl();
                if (u == null) return false;
                String scheme = u.getScheme();
                if (scheme == null) return false;
                if (scheme.startsWith("http")) return false;
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, u));
                } catch (Exception ignored) {
                }
                return true;
            }

            @Override
            public void onPageFinished(WebView view, String pageUrl) {
                super.onPageFinished(view, pageUrl);
                if (desktopMode) {
                    // 覆盖页面自带的 device-width viewport，锁定桌面宽度
                    view.evaluateJavascript(
                            "(function(){var m=document.querySelector('meta[name=viewport]');"
                            + "if(!m){m=document.createElement('meta');m.name='viewport';document.head.appendChild(m);}"
                            + "m.setAttribute('content','width=" + DESKTOP_WIDTH_DP + ", initial-scale=1');})();",
                            null);
                }
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                progress.setProgress(newProgress);
                progress.setVisibility(newProgress >= 100 ? View.GONE : View.VISIBLE);
            }

            @Override
            public void onReceivedTitle(WebView view, String pageTitle) {
                if (pageTitle != null && !pageTitle.trim().isEmpty()) {
                    title.setText(pageTitle.trim());
                }
            }
        });

        ImageButton back = (ImageButton) findViewById(R.id.btnBack);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeOrBack();
            }
        });
        ImageButton more = (ImageButton) findViewById(R.id.btnWebMore);
        more.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showWebMenu(v);
            }
        });

        web.loadUrl(url);
    }

    private void closeOrBack() {
        if (web.canGoBack()) {
            web.goBack();
        } else {
            finish();
        }
    }

    private void showWebMenu(View anchor) {
        PopupMenu pm = new PopupMenu(this, anchor);
        pm.getMenu().add(0, WM_REFRESH, 0, "刷新");
        pm.getMenu().add(0, WM_COPY, 1, "复制链接");
        pm.getMenu().add(0, WM_EXTERNAL, 2, "用系统浏览器打开");
        pm.getMenu().add(0, WM_SHARE, 3, "分享");
        pm.getMenu().add(0, WM_DESKTOP, 4, "桌面模式");
        pm.getMenu().findItem(WM_DESKTOP).setCheckable(true);
        pm.getMenu().findItem(WM_DESKTOP).setChecked(desktopMode);
        pm.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            @Override
            public boolean onMenuItemClick(MenuItem item) {
                switch (item.getItemId()) {
                    case WM_REFRESH:
                        web.reload();
                        return true;
                    case WM_COPY:
                        Util.copyText(WebActivity.this, web.getUrl() == null ? url : web.getUrl());
                        return true;
                    case WM_EXTERNAL:
                        Util.openExternal(WebActivity.this, web.getUrl() == null ? url : web.getUrl());
                        return true;
                    case WM_SHARE:
                        try {
                            String shareUrl = web.getUrl() == null ? url : web.getUrl();
                            Intent i = new Intent(Intent.ACTION_SEND);
                            i.setType("text/plain");
                            i.putExtra(Intent.EXTRA_TEXT, shareUrl);
                            startActivity(Intent.createChooser(i, "分享到"));
                        } catch (Exception ignored) {
                        }
                        return true;
                    case WM_DESKTOP:
                        desktopMode = !desktopMode;
                        applyDesktopMode();
                        return true;
                    default:
                        return false;
                }
            }
        });
        pm.show();
    }

    // 切换桌面/手机模式：UA + 渲染宽度一起改，重载后 onPageFinished 覆盖 viewport 锁定桌面宽度
    private void applyDesktopMode() {
        WebSettings s = web.getSettings();
        if (desktopMode) {
            s.setUserAgentString(DESKTOP_UA);
            // 关掉 overview 模式，避免页面被整体缩小塞进屏幕
            s.setLoadWithOverviewMode(false);
            setRenderWidth(web, dpToPx(DESKTOP_WIDTH_DP));
        } else {
            s.setUserAgentString(defaultUa.length() > 0 ? defaultUa : s.getUserAgentString());
            s.setLoadWithOverviewMode(true);
            setRenderWidth(web, null);
        }
        web.reload();
    }

    private int dpToPx(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    // 桌面模式把 WebView 渲染宽度锁到 1024dp（外层 HorizontalScrollView 可横向滚动）；
    // 手机模式还原为跟随屏幕宽度
    private void setRenderWidth(WebView view, Integer widthPx) {
        ViewGroup.LayoutParams lp = view.getLayoutParams();
        if (lp == null) return;
        lp.width = (widthPx != null) ? widthPx : ViewGroup.LayoutParams.MATCH_PARENT;
        view.requestLayout();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (!ThemeHelper.SYSTEM.equals(ThemeHelper.mode(this))) return;
        int night = newConfig.uiMode & Configuration.UI_MODE_NIGHT_MASK;
        if (night != lastNightMode) {
            lastNightMode = night;
            recreate();
        }
    }

    @Override
    public void onBackPressed() {
        closeOrBack();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (web != null) web.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (web != null) web.onResume();
    }

    @Override
    protected void onDestroy() {
        if (web != null) {
            web.setVisibility(View.GONE);
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }
}
