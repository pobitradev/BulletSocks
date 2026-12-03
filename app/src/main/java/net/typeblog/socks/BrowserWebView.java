package net.typeblog.socks;

import android.content.Context;
import android.util.AttributeSet;
import android.webkit.WebView;

/**
 * WebView that forwards scroll changes to a listener (v1.7).
 *
 * The Browser tab's auto-hide chrome (Via's "Scroll to hide/show")
 * needs the page's scroll position. View.OnScrollChangeListener
 * only exists from API 23 while the app supports API 21, so the
 * scroll callback is taken from the view itself: WebView's
 * onScrollChanged has existed since API 1 and fires for programmatic
 * and touch scrolling alike. The listener is optional and its
 * absence changes nothing about rendering.
 */
public class BrowserWebView extends WebView {

    public interface ScrollListener {
        void onWebScrollChanged(int l, int t, int oldl, int oldt);
    }

    private ScrollListener mScrollListener;

    public BrowserWebView(Context context) {
        super(context);
    }

    public BrowserWebView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public BrowserWebView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public void setScrollListener(ScrollListener listener) {
        mScrollListener = listener;
    }

    @Override
    protected void onScrollChanged(int l, int t, int oldl, int oldt) {
        super.onScrollChanged(l, t, oldl, oldt);
        ScrollListener listener = mScrollListener;
        if (listener != null) {
            listener.onWebScrollChanged(l, t, oldl, oldt);
        }
    }
}
