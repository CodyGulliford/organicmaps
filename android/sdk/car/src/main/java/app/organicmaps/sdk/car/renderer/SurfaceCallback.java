package app.organicmaps.sdk.car.renderer;

import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.os.Build;
import android.view.Surface;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.car.app.CarContext;
import androidx.car.app.SurfaceContainer;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.LifecycleOwner;
import app.organicmaps.sdk.Framework;
import app.organicmaps.sdk.MapRenderingListener;
import app.organicmaps.sdk.location.LocationHelper;
import app.organicmaps.sdk.util.Config;
import app.organicmaps.sdk.util.SpeedometerMode;
import app.organicmaps.sdk.util.log.Logger;
import java.util.Objects;

final class SurfaceCallback extends SurfaceCallbackBase
{
  private static final String TAG = SurfaceCallback.class.getSimpleName();

  private static final String VIRTUAL_DISPLAY_NAME = "OM_Android_Auto_Display";

  private static final int VIRTUAL_DISPLAY_FLAGS =
      DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION | DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY;

  @NonNull
  private final app.organicmaps.sdk.display.DisplayManager mDisplayManager;

  @NonNull
  private final LifecycleOwner mLifecycleOwner;

  @NonNull
  private final LocationHelper mLocationHelper;

  @NonNull
  private final MapRenderingListener mMapRenderingListener;

  @Nullable
  private VirtualDisplay mVirtualDisplay;
  @Nullable
  private CarPresentation mPresentation;

  private int mHostWidth;
  private int mHostHeight;
  private int mHostDpi;
  @Nullable
  private Surface mHostSurface;
  @NonNull
  private final Rect mHostVisibleArea = new Rect();
  @NonNull
  private final Rect mHostStableArea = new Rect();
  @Nullable
  private CarSurfaceBudget.Frame mFrame;

  private int mCurrentSpeed = 0;
  @NonNull
  private String mSpeedUnits = "";
  @Nullable
  private Integer mSpeedLimit;
  @Framework.SpeedLimitSignType
  private int mSpeedLimitSignType = Framework.SpeedLimitSignType.VIENNA;
  private boolean mAlertForced = false;

  public SurfaceCallback(@NonNull CarContext carContext, @NonNull LifecycleOwner lifecycleOwner,
                         @NonNull LocationHelper locationHelper, @NonNull MapRenderingListener mapRenderingListener,
                         @NonNull app.organicmaps.sdk.display.DisplayManager displayManager)
  {
    super(carContext);
    mLifecycleOwner = lifecycleOwner;
    mLocationHelper = locationHelper;
    mMapRenderingListener = mapRenderingListener;
    mDisplayManager = displayManager;
    CarSurfaceBudget.setRelayout(mSurfaceRelayout);
    SpeedometerMode.addListener(mSpeedometerListener);
  }

  @NonNull
  private final CarSurfaceBudget.Relayout mSurfaceRelayout = this::relayout;
  @NonNull
  private final SpeedometerMode.Listener mSpeedometerListener = this::relayout;

  @Override
  public void onSurfaceAvailable(@NonNull SurfaceContainer surfaceContainer)
  {
    mHostWidth = surfaceContainer.getWidth();
    mHostHeight = surfaceContainer.getHeight();
    mHostDpi = surfaceContainer.getDpi();
    mHostSurface = surfaceContainer.getSurface();
    applyHostSurface();
    startPresenting();
  }

  @Override
  public void onVisibleAreaChanged(@NonNull Rect visibleArea)
  {
    // Keep the host rect. Scaling it again after a quality change would inset the map twice.
    mHostVisibleArea.set(visibleArea);
    Logger.i(TAG, "Visible area host " + visibleArea);
    applyHostSurface();
  }

  @Override
  public void onStableAreaChanged(@NonNull Rect stableArea)
  {
    // Stable area is the rect after a split-screen animation. Recompute even when it matches the
    // last visible rect, so a new surface shape is not left on the previous projection.
    Logger.i(TAG, "Stable area host " + stableArea);
    mHostStableArea.set(stableArea);
    if (CarSurfaceBudget.isEmpty(mHostVisibleArea))
      mHostVisibleArea.set(stableArea);
    applyHostSurface();
  }

  private void relayout()
  {
    if (mHostSurface == null)
      return;
    applyHostSurface();
  }

  private void applyHostSurface()
  {
    final Rect area = !CarSurfaceBudget.isEmpty(mHostVisibleArea) ? mHostVisibleArea : mHostStableArea;
    final CarSurfaceBudget.Frame frame = CarSurfaceBudget.frame(
        mHostWidth, mHostHeight, mHostDpi, Config.isCarImageQualityReduced(), Config.isLargeSpeedometer(), area);
    mFrame = frame;
    setInputScale(frame.inputScale);
    setMapHost(frame.mapHost);
    limitFrameRate(mHostSurface);
    Logger.i(TAG, "Host surface " + frame.hostWidth + "x" + frame.hostHeight + " map " + frame.mapHost + " buffer "
                      + frame.bufferWidth + "x" + frame.bufferHeight + " aspect " + frame.aspect + " engineDpi "
                      + frame.dpi + " visualScale " + frame.visualScale + " anchor " + frame.anchorX + ","
                      + frame.anchorY);

    // The virtual display matches the head-unit surface. A smaller display is drawn into one corner.
    if (mVirtualDisplay == null)
    {
      final DisplayManager displayManager = ContextCompat.getSystemService(mCarContext, DisplayManager.class);
      mVirtualDisplay = Objects.requireNonNull(displayManager)
                            .createVirtualDisplay(VIRTUAL_DISPLAY_NAME, frame.hostWidth, frame.hostHeight, frame.dpi,
                                                  mHostSurface, VIRTUAL_DISPLAY_FLAGS);
    }
    else
    {
      mVirtualDisplay.setSurface(mHostSurface);
      mVirtualDisplay.resize(frame.hostWidth, frame.hostHeight, frame.dpi);
    }

    if (mPresentation == null)
      createPresentation();
    if (mPresentation != null)
    {
      final Rect inset = !CarSurfaceBudget.isEmpty(mHostVisibleArea)
                           ? mHostVisibleArea
                           : CarSurfaceBudget.rect(0, 0, frame.hostWidth, frame.hostHeight);
      mPresentation.setVisibleArea(inset);
      mPresentation.applyFrame(frame);
    }
    pushVisibleArea(frame);
  }

  private void pushVisibleArea(@NonNull CarSurfaceBudget.Frame frame)
  {
    final Rect render = frame.visibleViewport;
    Logger.i(TAG, "Viewport host " + mHostVisibleArea + " render " + render + " buffer " + frame.bufferWidth + "x"
                      + frame.bufferHeight + " aspect " + frame.aspect);
    // Gesture code reads this in buffer pixels. Do not scale it a second time.
    setRenderVisibleArea(render);
    // The host sends the visible area after the surface. Skip the native call until that rect exists
    // so a headless test, which has no map engine, can still build the presentation.
    if (!CarSurfaceBudget.isEmpty(mHostVisibleArea))
      Framework.nativeSetVisibleRect(render.left, render.top, render.right, render.bottom);
  }

  private static void limitFrameRate(@Nullable Surface surface)
  {
    if (surface == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.R)
      return;
    // Default compatibility: a late frame must not block the buffer queue the way a fixed source does.
    surface.setFrameRate(CarSurfaceBudget.FRAME_RATE_HZ, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT);
  }

  @Override
  public void onSurfaceDestroyed(@NonNull SurfaceContainer surfaceContainer)
  {
    Logger.d(TAG, "Surface destroyed");

    stopPresenting();
    if (mVirtualDisplay != null)
      mVirtualDisplay.setSurface(null);
  }

  void destroy()
  {
    CarSurfaceBudget.setRelayout(null);
    SpeedometerMode.removeListener(mSpeedometerListener);
    mHostSurface = null;
    clearPresentation();

    if (mVirtualDisplay != null)
    {
      mVirtualDisplay.release();
      mVirtualDisplay = null;
    }
  }

  void stopPresenting()
  {
    if (mPresentation != null)
      mPresentation.stopPresenting();
  }

  void startPresenting()
  {
    if (mPresentation != null && mDisplayManager.isCarDisplayUsed())
      mPresentation.startPresenting();
  }

  void setCurrentSpeed(int speed, @NonNull String units)
  {
    mCurrentSpeed = speed;
    mSpeedUnits = units;
    if (mPresentation != null)
      mPresentation.setCurrentSpeed(speed, units);
  }

  void setSpeedLimit(@Nullable Integer speedLimit)
  {
    mSpeedLimit = speedLimit;
    if (mPresentation != null)
      mPresentation.setSpeedLimit(speedLimit);
  }

  void setSpeedLimitSignType(@Framework.SpeedLimitSignType int type)
  {
    mSpeedLimitSignType = type;
    if (mPresentation != null)
      mPresentation.setSpeedLimitSignType(type);
  }

  void setAlertForced(boolean alertForced)
  {
    mAlertForced = alertForced;
    if (mPresentation != null)
      mPresentation.setAlertForced(alertForced);
  }

  private void createPresentation()
  {
    if (mVirtualDisplay == null)
      return;

    mPresentation = new CarPresentation(mCarContext, mVirtualDisplay.getDisplay(), mLifecycleOwner, mLocationHelper,
                                        mMapRenderingListener);
    mPresentation.create();
    mPresentation.setCurrentSpeed(mCurrentSpeed, mSpeedUnits);
    mPresentation.setSpeedLimit(mSpeedLimit);
    mPresentation.setSpeedLimitSignType(mSpeedLimitSignType);
    mPresentation.setAlertForced(mAlertForced);
  }

  private void clearPresentation()
  {
    if (mPresentation != null)
    {
      mPresentation.destroy();
      mPresentation = null;
    }
  }
}
