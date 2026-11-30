package app.organicmaps.sdk;

import app.organicmaps.sdk.routing.RoutingController;

/**
 * Session toggle between the tilted navigation camera and a flat 2D map.
 * The saved 3D preference is left alone. An active route is not cancelled.
 * While browsing, the choice sticks. Starting or stopping navigation reapplies it so route-following
 * cannot leave the camera on the opposite setting.
 */
public final class MapPerspective
{
  private static boolean sOn;
  private static boolean sOverridden;

  private MapPerspective() {}

  public static boolean isOn()
  {
    // Navigation enables the saved tilt without a button press. Read it back if this process
    // has not been told about that transition yet (activity recreated mid-route).
    if (!sOverridden && RoutingController.get().isNavigating())
      sOn = savedPerspectiveAllowed();
    return sOn;
  }

  public static void toggle()
  {
    sOverridden = true;
    sOn = !sOn;
    apply();
  }

  /**
   * Keeps the camera matched to {@link #isOn()} across navigation start and stop.
   * Register once from the application so phone and car screens share the same state.
   */
  public static void onNavigationStateChanged(boolean navigating)
  {
    if (sOverridden)
    {
      apply();
      return;
    }
    if (navigating)
      sOn = savedPerspectiveAllowed();
    else
      sOn = false;
  }

  private static void apply()
  {
    if (Map.isEngineCreated())
      Framework.nativeSetAutoPerspective(sOn);
  }

  private static boolean savedPerspectiveAllowed()
  {
    if (!Map.isEngineCreated())
      return false;
    final Framework.Params3dMode mode = new Framework.Params3dMode();
    Framework.nativeGet3dMode(mode);
    return mode.enabled;
  }

  /** Installs the process-wide navigation listener. Safe to call once from {@code Application.onCreate}. */
  public static void installNavigationListener()
  {
    RoutingController.get().addNavigationStateListener(MapPerspective::onNavigationStateChanged);
  }
}
