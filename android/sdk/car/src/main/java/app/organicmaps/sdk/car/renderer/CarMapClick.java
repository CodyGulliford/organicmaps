package app.organicmaps.sdk.car.renderer;

import androidx.annotation.Nullable;

/**
 * Map taps on Android Auto when place selection is enabled. The session consumes a tap that only hides the route
 * prompt.
 */
public final class CarMapClick
{
  public interface Handler
  {
    /**
     * @return true when the tap toggled the prompt and must not select a place or start a trip
     */
    boolean onMapClick();
  }

  @Nullable
  private static Handler sHandler;

  private CarMapClick() {}

  public static void setHandler(@Nullable Handler handler)
  {
    sHandler = handler;
  }

  static boolean consume()
  {
    final Handler handler = sHandler;
    return handler != null && handler.onMapClick();
  }
}
