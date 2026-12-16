package cn.tide.player;

import android.content.Context;
import android.graphics.*;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewOutlineProvider;
import java.util.Random;

/** A square cover scaled in a 600-unit coordinate space. */
public final class Seascape extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int seed;

    public Seascape(Context context, AttributeSet attrs) {
        super(context, attrs);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, getWidth(), getHeight(), getWidth() * .075f);
            }
        });
        setClipToOutline(true);
        setElevation(9 * getResources().getDisplayMetrics().density);
    }

    public void setSeed(int value) {
        if (seed == value) return;
        seed = value;
        invalidate();
    }

    @Override protected void onMeasure(int width, int height) {
        float dp = getResources().getDisplayMetrics().density;
        int limit = Math.min(356, Math.max(194, getResources().getConfiguration().screenHeightDp - 426));
        int side = Math.min((int) (limit * dp), (int) (MeasureSpec.getSize(width) * .92));
        setMeasuredDimension(side, side);
    }

    @Override protected void onDraw(Canvas c) {
        c.scale(getWidth() / 600f, getHeight() / 600f);
        Random r = new Random(seed);
        int sky = new int[]{0xff163658, 0xff47396d, 0xff154b58}[Math.floorMod(seed, 3)];
        paint.setShader(new LinearGradient(0, 0, 0, 360, new int[]{sky, 0xff639da9, 0xffffcf9a},
                new float[]{0, .68f, 1}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, 600, 365, paint);
        paint.setShader(null);
        paint.setColor(0x99fffbe2);
        for (int i = 0; i < 95; i++) {
            c.drawCircle(r.nextInt(600), r.nextInt(240), r.nextFloat() * 1.6f, paint);
        }
        float x = 365 + r.nextInt(80);
        paint.setShader(new RadialGradient(x, 223, 172, 0x99ffe3a1, 0x00ffe3a1, Shader.TileMode.CLAMP));
        c.drawCircle(x, 223, 172, paint);
        paint.setShader(null);
        paint.setColor(0xffffe9bd);
        c.drawCircle(x, 223, 72, paint);
        ridge(c, r, 0xff608590, 280, 88, false);
        ridge(c, r, 0xff326071, 300, 110, true);
        ridge(c, r, 0xff173c50, 345, 160, false);
        paint.setShader(new LinearGradient(0, 360, 0, 600, 0xff65b5b4, 0xff0c3448, Shader.TileMode.CLAMP));
        c.drawRect(0, 360, 600, 600, paint);
        paint.setShader(null);
        for (int i = 0; i < 490; i++) {
            float y = r.nextFloat();
            boolean shimmer = i < 175;
            float left = shimmer ? x + (r.nextFloat() - .5f) * (116 - y * 84) : r.nextInt(600);
            paint.setColor(shimmer ? 0x99ffe2aa : 0x3344d3ce);
            c.drawRoundRect(left, 360 + y * 240, left + r.nextFloat() * 30,
                    361 + y * 243, 2, 2, paint);
        }
        // Small sailing boat and its reflection.
        paint.setColor(0xffffebc8);
        Path sail = new Path();
        sail.moveTo(241, 380); sail.lineTo(241, 450); sail.lineTo(205, 450); sail.close();
        sail.moveTo(248, 397); sail.lineTo(270, 450); sail.lineTo(248, 450); sail.close();
        c.drawPath(sail, paint);
        paint.setColor(0xff103546);
        Path hull = new Path();
        hull.moveTo(197, 455); hull.lineTo(279, 455); hull.lineTo(264, 468); hull.lineTo(208, 468);
        c.drawPath(hull, paint);
        paint.setColor(0x55213e4d);
        for (int i = 0; i < 8; i++) c.drawRect(205 + r.nextInt(24), 470 + i * 5,
                266 - r.nextInt(24), 473 + i * 5, paint);
        ridge(c, r, 0xff0c293a, 632, 148, true);
    }

    private void ridge(Canvas c, Random r, int color, int base, int height, boolean flip) {
        Path path = new Path();
        path.moveTo(0, 610);
        for (int i = 0; i <= 600; i += 4) {
            float t = (flip ? 600 - i : i) / 600f;
            float y = base + height * (t - .6f) + (float) (13 * Math.sin(17 * t)
                    + 8 * Math.cos(35 * t) + 5 * Math.sin(52 * t)) + r.nextFloat() * 4;
            path.lineTo(i, y);
        }
        path.lineTo(600, 610);
        paint.setColor(color);
        c.drawPath(path, paint);
    }
}
