package app.organicmaps.sdk.car.renderer;

import android.graphics.Rect;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import app.organicmaps.sdk.display.CarSurfaceMetrics;

/**
 * Sizes the Android Auto map from the head-unit {@code SurfaceContainer}.
 *
 * <p>The virtual display always matches the host surface, so the picture fills the car screen. Reduced
 * quality shrinks only the GL buffer; the {@link android.view.SurfaceView} scales that buffer up.
 * The dpi given to the map engine is capped. Gesture and visible-area coordinates stay in host pixels
 * and are divided by {@link Fit#inputScale}, then clamped to the buffer.
 */
public final class CarSurfaceBudget
{
  /** mdpi. Used only when the host does not report a dpi. */
  public static final int MIN_DPI = 160;

  /** Highest density given to the map engine. xxhdpi is 480 and would push visual scale to 3. */
  public static final int MAX_ENGINE_DPI = 240;

  /** GL buffer as a fraction of the host surface when reduced quality is on. */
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
    /** Virtual-display size. Always the host surface, so the picture is not stuck in a corner. */
    public final int hostWidth;
    public final int hostHeight;
    /** EGL buffer size. Smaller than the host only when reduced quality is on. */
    public final int bufferWidth;
    public final int bufferHeight;
    /** Dpi for the map engine, capped. Not necessarily the host dpi. */
    public final int dpi;
    /** Host-surface pixels per buffer pixel. */
    public final float inputScale;

    Fit(int hostWidth, int hostHeight, int bufferWidth, int bufferHeight, int dpi, float inputScale)
    {
      this.hostWidth = hostWidth;
      this.hostHeight = hostHeight;
      this.bufferWidth = bufferWidth;
      this.bufferHeight = bufferHeight;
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
    final int hostW = Math.max(hostWidth, 1);
    final int hostH = Math.max(hostHeight, 1);
    int bufferW = hostW;
    int bufferH = hostH;
    if (reduceQuality)
    {
      bufferW = Math.max(1, Math.round(hostW * REDUCED_QUALITY_SCALE));
      bufferH = Math.max(1, Math.round(hostH * REDUCED_QUALITY_SCALE));
    }

    int dpi = hostDpi > 0 ? hostDpi : MIN_DPI;
    dpi = Math.max(MIN_DPI, Math.min(dpi, MAX_ENGINE_DPI));
    CarSurfaceMetrics.setHostDpi(dpi);
    final float inputScale = hostW / (float) bufferW;
    return new Fit(hostW, hostH, bufferW, bufferH, dpi, inputScale);
  }

  /**
   * Visible area in buffer pixels, forced inside the current buffer. A rect that does not fit, or
   * that was already scaled once, becomes the full buffer so the map is not anchored off-screen.
   */
  @NonNull
  public static Rect clampVisible(@NonNull Rect renderPixels, int bufferWidth, int bufferHeight)
  {
    final int bufferW = Math.max(bufferWidth, 1);
    final int bufferH = Math.max(bufferHeight, 1);
    if (bufferW < 2 || bufferH < 2)
      return rect(0, 0, bufferW, bufferH);

    final int left = clamp(renderPixels.left, 0, bufferW);
    final int top = clamp(renderPixels.top, 0, bufferH);
    final int right = clamp(renderPixels.right, 0, bufferW);
    final int bottom = clamp(renderPixels.bottom, 0, bufferH);
    if (right - left < 2 || bottom - top < 2)
      return rect(0, 0, bufferW, bufferH);
    return rect(left, top, right, bottom);
  }

  private static int clamp(int value, int min, int max)
  {
    return Math.max(min, Math.min(value, max));
  }

  /** The unit-test Rect constructor does not assign its fields, so set them explicitly. */
  @NonNull
  static Rect rect(int left, int top, int right, int bottom)
  {
    final Rect rect = new Rect();
    rect.left = left;
    rect.top = top;
    rect.right = right;
    rect.bottom = bottom;
    return rect;
  }

  /** Field math. {@link Rect#width()} is not implemented in local unit tests. */
  static int width(@NonNull Rect rect)
  {
    return rect.right - rect.left;
  }

  static int height(@NonNull Rect rect)
  {
    return rect.bottom - rect.top;
  }

  static int centerX(@NonNull Rect rect)
  {
    return (rect.left + rect.right) / 2;
  }

  static boolean isEmpty(@NonNull Rect rect)
  {
    return rect.left >= rect.right || rect.top >= rect.bottom;
  }

  /**
   * One layout of the car surface. The map buffer has the same aspect as the map region, so a
   * split or narrow head unit is not stretched. The large speedometer takes half of the visible
   * area, split along the longer side.
   */
  public static final class Frame
  {
    public final int hostWidth;
    public final int hostHeight;
    public final int bufferWidth;
    public final int bufferHeight;
    public final int dpi;
    /** Host pixels of the map region per buffer pixel. Uniform, so the picture is not skewed. */
    public final float inputScale;
    /** {@code bufferWidth / bufferHeight}. Equal to the map region's aspect. */
    public final float aspect;
    /** Engine dpi / 160. */
    public final float visualScale;
    /** Map view, in host-surface pixels. */
    @NonNull
    public final Rect mapHost;
    /** Large speedometer, in host-surface pixels. Empty when that mode is off. */
    @NonNull
    public final Rect speedHost;
    /** Projection viewport in buffer pixels. The full map buffer. */
    @NonNull
    public final Rect viewport;
    /** Camera inset in buffer pixels. The whole viewport when the map view is already clear of buttons. */
    @NonNull
    public final Rect visibleViewport;
    /** Chase-camera anchor in buffer pixels, 72% of the way down the visible viewport. */
    public final int anchorX;
    public final int anchorY;
    /** True when the speedometer sits beside the map. False when it is stacked above the map. */
    public final boolean speedBesideMap;

    Frame(int hostWidth, int hostHeight, int bufferWidth, int bufferHeight, int dpi, float inputScale, float aspect,
          float visualScale, @NonNull Rect mapHost, @NonNull Rect speedHost, @NonNull Rect viewport,
          @NonNull Rect visibleViewport, int anchorX, int anchorY, boolean speedBesideMap)
    {
      this.hostWidth = hostWidth;
      this.hostHeight = hostHeight;
      this.bufferWidth = bufferWidth;
      this.bufferHeight = bufferHeight;
      this.dpi = dpi;
      this.inputScale = inputScale;
      this.aspect = aspect;
      this.visualScale = visualScale;
      this.mapHost = mapHost;
      this.speedHost = speedHost;
      this.viewport = viewport;
      this.visibleViewport = visibleViewport;
      this.anchorX = anchorX;
      this.anchorY = anchorY;
      this.speedBesideMap = speedBesideMap;
    }
  }

  /**
   * @param visibleHost head-unit visible area in host pixels. Null or empty means the whole surface.
   */
  @NonNull
  public static Frame frame(int hostWidth, int hostHeight, int hostDpi, boolean reduceQuality, boolean largeSpeedometer,
                            @Nullable Rect visibleHost)
  {
    final int hostW = Math.max(hostWidth, 1);
    final int hostH = Math.max(hostHeight, 1);
    final Rect host = rect(0, 0, hostW, hostH);
    final Rect visible = clampVisible(visibleHost != null ? visibleHost : host, hostW, hostH);

    final Rect mapHost;
    final Rect speedHost;
    final boolean beside;
    if (largeSpeedometer)
    {
      final int halfW = Math.max(1, width(visible) / 2);
      final int halfH = Math.max(1, height(visible) / 2);
      if (width(visible) >= height(visible))
      {
        // Wider than tall: speed on the left, map on the right.
        speedHost = rect(visible.left, visible.top, visible.left + halfW, visible.bottom);
        mapHost = rect(visible.left + halfW, visible.top, visible.right, visible.bottom);
        beside = true;
      }
      else
      {
        // Narrow or portrait: speed above the map.
        speedHost = rect(visible.left, visible.top, visible.right, visible.top + halfH);
        mapHost = rect(visible.left, visible.top + halfH, visible.right, visible.bottom);
        beside = false;
      }
    }
    else
    {
      // The map fills the surface. Its aspect is the surface aspect, not a leftover inset.
      mapHost = rect(host.left, host.top, host.right, host.bottom);
      speedHost = rect(0, 0, 0, 0);
      beside = false;
    }

    final int mapW = Math.max(1, width(mapHost));
    final int mapH = Math.max(1, height(mapHost));
    int bufferW = mapW;
    int bufferH = mapH;
    if (reduceQuality)
    {
      bufferW = Math.max(1, Math.round(mapW * REDUCED_QUALITY_SCALE));
      bufferH = Math.max(1, Math.round(mapH * REDUCED_QUALITY_SCALE));
    }

    int dpi = hostDpi > 0 ? hostDpi : MIN_DPI;
    dpi = Math.max(MIN_DPI, Math.min(dpi, MAX_ENGINE_DPI));
    CarSurfaceMetrics.setHostDpi(dpi);

    final float inputScale = mapW / (float) bufferW;
    final float aspect = bufferW / (float) bufferH;
    final Rect viewport = rect(0, 0, bufferW, bufferH);
    final Rect visibleViewport;
    if (largeSpeedometer)
      visibleViewport = rect(viewport.left, viewport.top, viewport.right, viewport.bottom);
    else
      visibleViewport = clampVisible(toRender(visible, inputScale), bufferW, bufferH);

    final int anchorX = clamp(centerX(visibleViewport), visibleViewport.left + 1,
                              Math.max(visibleViewport.left + 1, visibleViewport.right - 1));
    int anchorY = visibleViewport.top + Math.round(height(visibleViewport) * 0.72f);
    anchorY = clamp(anchorY, visibleViewport.top + 1, Math.max(visibleViewport.top + 1, visibleViewport.bottom - 1));

    return new Frame(hostW, hostH, bufferW, bufferH, dpi, inputScale, aspect, dpi / 160f, mapHost, speedHost, viewport,
                     visibleViewport, anchorX, anchorY, beside);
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
      return rect(host.left, host.top, host.right, host.bottom);
    return rect(Math.round(host.left / inputScale), Math.round(host.top / inputScale),
                Math.round(host.right / inputScale), Math.round(host.bottom / inputScale));
  }
}
