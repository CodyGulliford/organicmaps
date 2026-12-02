package app.organicmaps.sdk.display;

/**
 * Density of the Android Auto head-unit surface. The car presentation's resources can still report
 * the phone density, so the map reads this value instead.
 */
public final class CarSurfaceMetrics
{
  private static volatile int sHostDpi;

  private CarSurfaceMetrics() {}

  public static void setHostDpi(int dpi)
  {
    if (dpi > 0)
      sHostDpi = dpi;
  }

  public static int hostDpiOr(int fallback)
  {
    final int dpi = sHostDpi;
    return dpi > 0 ? dpi : fallback;
  }
}
