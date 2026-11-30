package app.organicmaps.sdk.car.renderer;

import android.graphics.Rect;
import androidx.annotation.NonNull;

/**
 * Caps the Android Auto map surface.
 *
 * <p>The car host hands over its full framebuffer. That image is H.264/H.265 encoded and sent to the
 * head unit, and the drape engine also turns the reported DPI into a visual scale (up to 4x, with an
 * extra imagery zoom at 2x and above). A phone-class DPI on a 1080p or wider car surface makes panning
 * and the projection itself feel late. The rendered virtual display is kept at or below
 * {@link #MAX_LONG_EDGE_PX} and {@link #MAX_DPI}; gesture coordinates stay in host pixels and are
 * scaled back by {@link Fit#inputScale}.
 */
public final class CarSurfaceBudget
{
  /** Longest rendered edge. 1280 covers a typical wide head unit without a 1080p+ encode. */
  public static final int MAX_LONG_EDGE_PX = 1280;

  /** mdpi. Below this, {@code DPI2VS} is already clamped to the engine minimum. */
  public static final int MIN_DPI = 160;

  /**
   * xxhdpi is 480 and would push visual scale to 3. 240 keeps the scale at 1.5, under the extra
   * tile-zoom threshold of 2.
   */
  public static final int MAX_DPI = 240;

  /** Matches {@code Map}'s car frame budget. The virtual-display swap is often not vsync-limited. */
  public static final float FRAME_RATE_HZ = 20f;

  public static final class Fit
  {
    public final int width;
    public final int height;
    public final int dpi;
    /** Host-surface pixels per rendered pixel. 1 when the host surface is already small enough. */
    public final float inputScale;

    Fit(int width, int height, int dpi, float inputScale)
    {
      this.width = width;
      this.height = height;
      this.dpi = dpi;
      this.inputScale = inputScale;
    }
  }

  private CarSurfaceBudget() {}

  @NonNull
  public static Fit fit(int hostWidth, int hostHeight, int hostDpi)
  {
    int width = Math.max(hostWidth, 1);
    int height = Math.max(hostHeight, 1);
    final int longEdge = Math.max(width, height);
    float inputScale = 1f;
    if (longEdge > MAX_LONG_EDGE_PX)
    {
      inputScale = longEdge / (float) MAX_LONG_EDGE_PX;
      width = Math.max(1, Math.round(width / inputScale));
      height = Math.max(1, Math.round(height / inputScale));
    }

    int dpi = hostDpi > 0 ? hostDpi : MIN_DPI;
    if (inputScale > 1f)
      dpi = Math.round(dpi / inputScale);
    dpi = Math.max(MIN_DPI, Math.min(dpi, MAX_DPI));
    return new Fit(width, height, dpi, inputScale);
  }

  public static float toRender(float hostPx, float inputScale)
  {
    if (inputScale <= 1f)
      return hostPx;
    return hostPx / inputScale;
  }

  @NonNull
  public static Rect toRender(@NonNull Rect host, float inputScale)
  {
    if (inputScale <= 1f)
      return new Rect(host);
    return new Rect(Math.round(host.left / inputScale), Math.round(host.top / inputScale),
                    Math.round(host.right / inputScale), Math.round(host.bottom / inputScale));
  }
}
