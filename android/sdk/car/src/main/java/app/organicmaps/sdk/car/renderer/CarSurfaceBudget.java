package app.organicmaps.sdk.car.renderer;

import android.graphics.Rect;
import androidx.annotation.NonNull;
import app.organicmaps.sdk.display.CarSurfaceMetrics;

/**
 * Sizes the Android Auto map from the head-unit {@code SurfaceContainer}.
 *
 * <p>The virtual display uses the host width, height and dpi. Gesture coordinates are already in
 * those pixels, so they are not scaled. A missing dpi falls back to mdpi. The last host dpi is
 * kept so the map engine does not pick up the phone's density from the presentation resources.
 */
public final class CarSurfaceBudget
{
  /** mdpi. Used only when the host does not report a dpi. */
  public static final int MIN_DPI = 160;

  /**
   * 30 fps. The head unit encodes this surface; 60 fps at the full display size queued frames and the
   * picture arrived late. 30 is still enough for the arrow to move smoothly.
   */
  public static final float FRAME_RATE_HZ = 30f;

  public static final class Fit
  {
    public final int width;
    public final int height;
    public final int dpi;
    /** Host-surface pixels per rendered pixel. Always 1: the map matches the head unit. */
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
    final int width = Math.max(hostWidth, 1);
    final int height = Math.max(hostHeight, 1);
    final int dpi = hostDpi > 0 ? hostDpi : MIN_DPI;
    CarSurfaceMetrics.setHostDpi(dpi);
    return new Fit(width, height, dpi, 1f);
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
