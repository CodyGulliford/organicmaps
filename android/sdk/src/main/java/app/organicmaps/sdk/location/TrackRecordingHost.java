package app.organicmaps.sdk.location;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Starts and stops the app's track recorder from Android Auto without a dependency from the car
 * library back to the application module. The application installs the {@link Controller} that owns
 * the foreground service. Recorded tracks are saved through {@link TrackRecorder#saveAndStop()}.
 */
public final class TrackRecordingHost
{
  public interface Controller
  {
    void start(@NonNull Context context);

    /**
     * Saves the current recording the same way the phone does, then stops the foreground service.
     *
     * @return {@code false} when there was nothing to save
     */
    boolean saveAndStop(@NonNull Context context);
  }

  public interface Listener
  {
    void onTrackRecordingChanged(boolean recording);
  }

  @Nullable
  private static Controller sController;

  private static final List<Listener> sListeners = new CopyOnWriteArrayList<>();

  private TrackRecordingHost() {}

  public static void setController(@Nullable Controller controller)
  {
    sController = controller;
  }

  public static void addListener(@NonNull Listener listener)
  {
    sListeners.add(listener);
  }

  public static void removeListener(@NonNull Listener listener)
  {
    sListeners.remove(listener);
  }

  public static boolean isRecording()
  {
    return TrackRecorder.nativeIsTrackRecordingEnabled();
  }

  public static void start(@NonNull Context context)
  {
    final Controller controller = sController;
    if (controller != null)
      controller.start(context);
    else if (!TrackRecorder.nativeIsTrackRecordingEnabled())
      TrackRecorder.nativeStartTrackRecording();
    dispatch(isRecording());
  }

  /**
   * @return {@code false} when there was nothing to save
   */
  public static boolean saveAndStop(@NonNull Context context)
  {
    final Controller controller = sController;
    final boolean saved;
    if (controller != null)
      saved = controller.saveAndStop(context);
    else
      saved = TrackRecorder.saveAndStop();
    dispatch(isRecording());
    return saved;
  }

  /** The service also publishes changes that did not go through {@link #start}. */
  public static void dispatch(boolean recording)
  {
    for (final Listener listener : sListeners)
      listener.onTrackRecordingChanged(recording);
  }
}
