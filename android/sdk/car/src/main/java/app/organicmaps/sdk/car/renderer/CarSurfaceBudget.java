package app.organicmaps.sdk.car.renderer;

import android.graphics.Rect;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import app.organicmaps.sdk.display.CarSurfaceMetrics;

/**
 * Sizes the Android Auto map from the head-unit {@code SurfaceContainer}.
 *
 * <p>The virtual display keeps the host pixel size unless reduced quality is on. The dpi passed to
 * the map engine is capped so a phone-class density does not scale symbols and tiles up to 4×.
 * Gesture coordinates stay in host pixels and are divided by {@link Fit#inputScale}.
 */
public final class CarSurfaceBudget
{
  /** mdpi. Used only when the host does not report a dpi. */
  public static final int MIN_DPI = 160;

  /** Highest density given to the map engine. xxhdpi is 480 and would push visual scale to 3. */
  public static final int MAX_ENGINE_DPI = 240;

  /** Rendered fraction of the host surface when reduced quality is on. The head unit upscales it. */
  public static final float REDUCED_QUALITY_SCALE = 0.75f;

  /**
   * 30 fps. The head unit encodes this surface; 60 fps at the full display size queued frames and the
   * picture arrived late. 30 is still enough for the arrow to move smoothly.
   */
  public static final float FRAME_RATE_HZ = 30f;

  public interface Relayout
  {
    void onCarSurfaceBudgetChanged();
  }

  @Nullable
  private static Relayout sRelayout;

  public static final class Fit
  {
    public final int width;
    public final int height;
    /** Dpi for the map engine, capped. Not necessarily the host dpi. */
    public final int dpi;
    /** Host-surface pixels per rendered pixel. */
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

  public static void setRelayout(@Nullable Relayout relayout)
  {
    sRelayout = relayout;
  }

  /** Ask the current car surface to apply a new quality setting. */
  public static void requestRelayout()
  {
    final Relayout relayout = sRelayout;
    if (relayout != null)
      relayout.onCarSurfaceBudgetChanged();
  }

  @NonNull
  public static Fit fit(int hostWidth, int hostHeight, int hostDpi)
  {
    return fit(hostWidth, hostHeight, hostDpi, false);
  }

  @NonNull
  public static Fit fit(int hostWidth, int hostHeight, int hostDpi, boolean reduceQuality)
  {
    int width = Math.max(hostWidth, 1);
    int height = Math.max(hostHeight, 1);
    float inputScale = 1f;
    if (reduceQuality)
    {
      inputScale = 1f / REDUCED_QUALITY_SCALE;
      width = Math.max(1, Math.round(width * REDUCED_QUALITY_SCALE));
      height = Math.max(1, Math.round(height * REDUCED_QUALITY_SCALE));
    }

    int dpi = hostDpi > 0 ? hostDpi : MIN_DPI;
    dpi = Math.max(MIN_DPI, Math.min(dpi, MAX_ENGINE_DPI));
    CarSurfaceMetrics.setHostDpi(dpi);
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
