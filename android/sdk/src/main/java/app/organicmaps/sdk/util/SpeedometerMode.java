package app.organicmaps.sdk.util;

import androidx.annotation.NonNull;
import java.util.concurrent.CopyOnWriteArrayList;

/** Notifies the phone and the car map when the large speedometer switch changes. */
public final class SpeedometerMode
{
  public interface Listener
  {
    void onSpeedometerSizeChanged();
  }

  @NonNull
  private static final CopyOnWriteArrayList<Listener> LISTENERS = new CopyOnWriteArrayList<>();

  private SpeedometerMode() {}

  public static void addListener(@NonNull Listener listener)
  {
    LISTENERS.addIfAbsent(listener);
  }

  public static void removeListener(@NonNull Listener listener)
  {
    LISTENERS.remove(listener);
  }

  public static void setLarge(boolean large)
  {
    Config.setLargeSpeedometer(large);
    for (final Listener listener : LISTENERS)
      listener.onSpeedometerSizeChanged();
  }
}
