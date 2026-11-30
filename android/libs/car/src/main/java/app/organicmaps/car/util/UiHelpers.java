package app.organicmaps.car.util;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.car.app.CarContext;
import androidx.car.app.OnScreenResultListener;
import androidx.car.app.Screen;
import androidx.car.app.model.Action;
import androidx.car.app.model.ActionStrip;
import androidx.car.app.model.CarColor;
import androidx.car.app.model.CarIcon;
import androidx.car.app.model.Row;
import androidx.car.app.navigation.model.MapController;
import androidx.core.graphics.drawable.IconCompat;
import app.organicmaps.car.R;
import app.organicmaps.car.screens.settings.SettingsScreen;
import app.organicmaps.sdk.Map;
import app.organicmaps.sdk.MapPerspective;
import app.organicmaps.sdk.bookmarks.data.MapObject;
import app.organicmaps.sdk.bookmarks.data.Metadata;
import app.organicmaps.sdk.car.renderer.Renderer;
import app.organicmaps.sdk.car.screens.BaseMapScreen;
import app.organicmaps.sdk.editor.OpeningHours;
import app.organicmaps.sdk.editor.data.Timetable;
import app.organicmaps.sdk.location.LocationHelper;
import app.organicmaps.sdk.location.LocationState;
import app.organicmaps.sdk.location.LocationUtils;
import app.organicmaps.sdk.location.TrackRecordingHost;
import app.organicmaps.utils.Utils;
import java.util.Calendar;

public final class UiHelpers
{
  @NonNull
  public static ActionStrip createSettingsActionStrip(@NonNull BaseMapScreen mapScreen,
                                                      @NonNull Renderer surfaceRenderer)
  {
    return new ActionStrip.Builder().addAction(createSettingsAction(mapScreen, surfaceRenderer)).build();
  }

  @NonNull
  public static ActionStrip createMapActionStrip(@NonNull CarContext context, @NonNull Renderer surfaceRenderer,
                                                 @NonNull LocationHelper locationHelper)
  {
    return createMapActionStrip(context, surfaceRenderer, locationHelper, false, null);
  }

  /**
   * Right-hand map strip. At most four actions.
   *
   * @param perspective when true, the location button is replaced by the flat/3D toggle. The caller
   *                    adds location to the other action strip.
   * @param onPerspectiveChanged invalidates the screen after the toggle. Required when {@code perspective} is true.
   */
  @NonNull
  public static ActionStrip createMapActionStrip(@NonNull CarContext context, @NonNull Renderer surfaceRenderer,
                                                 @NonNull LocationHelper locationHelper, boolean perspective,
                                                 @Nullable Runnable onPerspectiveChanged)
  {
    final CarIcon iconPlus = new CarIcon.Builder(IconCompat.createWithResource(context, R.drawable.ic_plus)).build();
    final CarIcon iconMinus = new CarIcon.Builder(IconCompat.createWithResource(context, R.drawable.ic_minus)).build();

    final Action panAction = new Action.Builder(Action.PAN).build();
    final Action zoomIn = new Action.Builder().setIcon(iconPlus).setOnClickListener(surfaceRenderer::onZoomIn).build();
    final Action zoomOut =
        new Action.Builder().setIcon(iconMinus).setOnClickListener(surfaceRenderer::onZoomOut).build();
    final ActionStrip.Builder builder =
        new ActionStrip.Builder().addAction(panAction).addAction(zoomIn).addAction(zoomOut);
    if (perspective)
      builder.addAction(createPerspectiveAction(context, onPerspectiveChanged));
    else
      builder.addAction(createLocationButton(context, locationHelper));
    return builder.build();
  }

  @NonNull
  public static MapController createMapController(@NonNull CarContext context, @NonNull Renderer surfaceRenderer,
                                                  @NonNull LocationHelper locationHelper)
  {
    return createMapController(context, surfaceRenderer, locationHelper, false, null);
  }

  @NonNull
  public static MapController createMapController(@NonNull CarContext context, @NonNull Renderer surfaceRenderer,
                                                  @NonNull LocationHelper locationHelper, boolean perspective,
                                                  @Nullable Runnable onPerspectiveChanged)
  {
    return new MapController.Builder()
        .setMapActionStrip(
            createMapActionStrip(context, surfaceRenderer, locationHelper, perspective, onPerspectiveChanged))
        .build();
  }

  @NonNull
  public static Action createLocationAction(@NonNull CarContext context, @NonNull LocationHelper locationHelper)
  {
    return createLocationButton(context, locationHelper);
  }

  /**
   * Map-strip toggle between the tilted camera and a flat 2D map. Icon only: map actions cannot have titles.
   * Tinted while the tilted view is on.
   */
  @NonNull
  public static Action createPerspectiveAction(@NonNull CarContext context, @Nullable Runnable onChanged)
  {
    final boolean tilted = MapPerspective.isOn();
    final int iconRes = tilted ? R.drawable.ic_perspective_on : R.drawable.ic_perspective_off;
    final CarIcon.Builder icon =
        new CarIcon.Builder(IconCompat.createWithResource(context, iconRes));
    if (tilted)
      icon.setTint(Colors.LOCATION_TINT);
    return new Action.Builder()
        .setIcon(icon.build())
        .setOnClickListener(() -> {
          MapPerspective.toggle();
          if (onChanged != null)
            onChanged.run();
        })
        .build();
  }

  /**
   * Starts or saves the same track recording the phone uses. Red while a recording is in progress.
   */
  @NonNull
  public static Action createTrackRecordingAction(@NonNull CarContext context, @NonNull Runnable onChanged)
  {
    final boolean recording = TrackRecordingHost.isRecording();
    final CarIcon.Builder icon =
        new CarIcon.Builder(IconCompat.createWithResource(context, R.drawable.ic_track_record));
    if (recording)
      icon.setTint(CarColor.RED);
    // Icon only. Navigation and map action strips reject custom titles; the map grid carries the words,
    // and a red tint is the "recording" state on the strip.
    return new Action.Builder()
        .setIcon(icon.build())
        .setOnClickListener(() -> toggleTrackRecording(context, onChanged))
        .build();
  }

  public static void toggleTrackRecording(@NonNull CarContext context, @NonNull Runnable onChanged)
  {
    if (!LocationUtils.checkFineLocationPermission(context))
    {
      androidx.car.app.CarToast
          .makeText(context, R.string.aa_track_needs_location, androidx.car.app.CarToast.LENGTH_LONG)
          .show();
      return;
    }
    if (TrackRecordingHost.isRecording())
    {
      if (!TrackRecordingHost.saveAndStop(context))
        androidx.car.app.CarToast
            .makeText(context, R.string.aa_track_nothing_to_save, androidx.car.app.CarToast.LENGTH_SHORT)
            .show();
    }
    else
    {
      TrackRecordingHost.start(context);
    }
    onChanged.run();
  }

  @NonNull
  public static Action createSettingsAction(@NonNull BaseMapScreen mapScreen, @NonNull Renderer surfaceRenderer)
  {
    return createSettingsAction(mapScreen, surfaceRenderer, null);
  }

  @NonNull
  public static Action createSettingsActionForResult(@NonNull BaseMapScreen mapScreen,
                                                     @NonNull Renderer surfaceRenderer,
                                                     @NonNull OnScreenResultListener onScreenResultListener)
  {
    return createSettingsAction(mapScreen, surfaceRenderer, onScreenResultListener);
  }

  @NonNull
  private static Action createSettingsAction(@NonNull BaseMapScreen mapScreen, @NonNull Renderer surfaceRenderer,
                                             @Nullable OnScreenResultListener onScreenResultListener)
  {
    final CarContext context = mapScreen.getCarContext();
    final CarIcon iconSettings =
        new CarIcon.Builder(IconCompat.createWithResource(context, R.drawable.ic_settings)).build();

    return new Action.Builder()
        .setIcon(iconSettings)
        .setOnClickListener(() -> {
          // Action.onClickListener for the Screen A maybe called even if the Screen B is shown now.
          // We need to check it
          // This may happen when we use PopToRootHack:
          //   * ScreenManager.popToRoot()
          //   * The root screen (A) is shown for a while
          //   * User clicks on some action
          //   * ScreenManager.push(new Screen())
          //   * New screen (B) is displayed now
          //   * Action.onClickListener is called for action from root screen (A)
          if (mapScreen.getScreenManager().getTop() != mapScreen)
            return;
          final Screen settingsScreen = new SettingsScreen(context, mapScreen.getOrganicMapsContext(), surfaceRenderer);
          if (onScreenResultListener != null)
            mapScreen.getScreenManager().pushForResult(settingsScreen, onScreenResultListener);
          else
            mapScreen.getScreenManager().push(settingsScreen);
        })
        .build();
  }

  @Nullable
  public static Row getPlaceOpeningHoursRow(@NonNull MapObject place, @NonNull CarContext context)
  {
    final String ohStr = place.getMetadata(Metadata.MetadataType.FMD_OPEN_HOURS);
    final Timetable[] timetables = OpeningHours.nativeTimetablesFromString(ohStr);
    final boolean isEmptyTT = (timetables == null || timetables.length == 0);

    if (ohStr.isEmpty() && isEmptyTT)
      return null;

    final Row.Builder builder = new Row.Builder();
    builder.setImage(
        new CarIcon.Builder(IconCompat.createWithResource(context, R.drawable.ic_operating_hours)).build());

    if (isEmptyTT)
      builder.setTitle(ohStr);
    else if (timetables[0].isFullWeek())
    {
      if (timetables[0].isFullday)
        builder.setTitle(context.getString(R.string.twentyfour_seven));
      else
      {
        final String shifts = timetables[0].formatOpenShifts(", ", context.getString(R.string.noon),
                                                             context.getString(R.string.midnight));
        // A day fully covered by breaks has no open shift; the place is closed.
        builder.setTitle(shifts.isEmpty() ? context.getString(R.string.day_off_today) : shifts);
      }
    }
    else
    {
      boolean containsCurrentWeekday = false;
      final int currentDay = Calendar.getInstance().get(Calendar.DAY_OF_WEEK);
      for (final Timetable tt : timetables)
      {
        if (tt.containsWeekday(currentDay))
        {
          containsCurrentWeekday = true;
          String openTime;

          if (tt.isFullday)
            openTime = Utils.unCapitalize(context.getString(R.string.editor_time_allday));
          else
            openTime =
                tt.formatOpenShifts(", ", context.getString(R.string.noon), context.getString(R.string.midnight));

          // A day fully covered by breaks has no open shift; the place is closed today.
          if (openTime.isEmpty())
            openTime = context.getString(R.string.day_off_today);
          builder.setTitle(openTime);

          break;
        }
      }
      // Show that place is closed today.
      if (!containsCurrentWeekday)
        builder.setTitle(context.getString(R.string.day_off_today));
    }

    return builder.build();
  }

  @NonNull
  private static Action createLocationButton(@NonNull CarContext context, @NonNull LocationHelper locationHelper)
  {
    final Action.Builder builder = new Action.Builder();
    final int locationMode = Map.isEngineCreated() ? LocationState.getMode() : LocationState.NOT_FOLLOW_NO_POSITION;
    CarColor tintColor = Colors.DEFAULT;

    @DrawableRes
    int drawableRes;
    switch (locationMode)
    {
    case LocationState.PENDING_POSITION, LocationState.NOT_FOLLOW_NO_POSITION ->
      drawableRes = R.drawable.ic_location_off;
    case LocationState.NOT_FOLLOW -> drawableRes = R.drawable.ic_not_follow;
    case LocationState.FOLLOW ->
    {
      drawableRes = R.drawable.ic_follow;
      tintColor = Colors.LOCATION_TINT;
    }
    case LocationState.FOLLOW_AND_ROTATE ->
    {
      drawableRes = R.drawable.ic_follow_and_rotate;
      tintColor = Colors.LOCATION_TINT;
    }
    default -> throw new IllegalArgumentException("Invalid button mode: " + locationMode);
    }

    final CarIcon icon =
        new CarIcon.Builder(IconCompat.createWithResource(context, drawableRes)).setTint(tintColor).build();
    builder.setIcon(icon);
    builder.setOnClickListener(() -> {
      LocationState.nativeSwitchToNextMode();
      if (!locationHelper.isActive() && LocationUtils.checkFineLocationPermission(context))
        locationHelper.start();
    });
    return builder.build();
  }
}
