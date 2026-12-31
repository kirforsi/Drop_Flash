package org.telegram.ui.Components;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.Drawable;
import android.view.View;

/**
 * Profile banner behind the avatar and name. Aspect-fill with center crop.
 * Hidden entirely when there is no banner, so the header layout is unchanged.
 */
public class DropGramBannerView extends View {

    private Drawable drawable;

    public DropGramBannerView(Context context) {
        super(context);
    }

    public void setDrawable(Drawable newDrawable) {
        if (drawable != null) {
            drawable.setCallback(null);
            if (drawable instanceof AnimatedImageDrawable) {
                ((AnimatedImageDrawable) drawable).stop();
            }
        }
        drawable = newDrawable;
        if (drawable != null) {
            drawable.setCallback(this);
            if (drawable instanceof AnimatedImageDrawable) {
                ((AnimatedImageDrawable) drawable).start();
            }
        }
        setVisibility(drawable == null ? GONE : VISIBLE);
        invalidate();
    }

    @Override
    protected boolean verifyDrawable(Drawable who) {
        return who == drawable || super.verifyDrawable(who);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (drawable == null) {
            return;
        }
        int width = getWidth();
        int height = getHeight();
        int intrinsicWidth = drawable.getIntrinsicWidth();
        int intrinsicHeight = drawable.getIntrinsicHeight();
        if (width <= 0 || height <= 0 || intrinsicWidth <= 0 || intrinsicHeight <= 0) {
            return;
        }
        float scale = Math.max(width / (float) intrinsicWidth, height / (float) intrinsicHeight);
        int scaledWidth = Math.round(intrinsicWidth * scale);
        int scaledHeight = Math.round(intrinsicHeight * scale);
        int left = (width - scaledWidth) / 2;
        int top = (height - scaledHeight) / 2;
        canvas.save();
        canvas.clipRect(0, 0, width, height);
        drawable.setBounds(left, top, left + scaledWidth, top + scaledHeight);
        drawable.draw(canvas);
        canvas.restore();
    }
}
