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
    CarSurfaceBudget.setRelayout(this::relayout);
  }

  @Override
  public void onSurfaceAvailable(@NonNull SurfaceContainer surfaceContainer)
  {
    mHostWidth = surfaceContainer.getWidth();
    mHostHeight = surfaceContainer.getHeight();
    mHostDpi = surfaceContainer.getDpi();
    mHostSurface = surfaceContainer.getSurface();
    applyHostSurface();

    if (mPresentation == null)
      createPresentation();
    startPresenting();
  }

  @Override
  public void onVisibleAreaChanged(@NonNull Rect visibleArea)
  {
    final Rect renderArea = scaleToRender(visibleArea);
    super.onVisibleAreaChanged(renderArea);
    if (mPresentation != null)
      mPresentation.setVisibleArea(renderArea);
  }

  @Override
  public void onStableAreaChanged(@NonNull Rect stableArea)
  {
    super.onStableAreaChanged(scaleToRender(stableArea));
  }

  private void relayout()
  {
    if (mHostSurface == null)
      return;
    applyHostSurface();
  }

  private void applyHostSurface()
  {
    final CarSurfaceBudget.Fit fit =
        CarSurfaceBudget.fit(mHostWidth, mHostHeight, mHostDpi, Config.isCarImageQualityReduced());
    setInputScale(fit.inputScale);
    limitFrameRate(mHostSurface);
    Logger.d(TAG, "Surface " + mHostWidth + "x" + mHostHeight + " rendering " + fit.width + "x" + fit.height + " @ "
                      + fit.dpi + " dpi, input scale " + fit.inputScale);

    if (mVirtualDisplay == null)
    {
      final DisplayManager displayManager = ContextCompat.getSystemService(mCarContext, DisplayManager.class);
      mVirtualDisplay = Objects.requireNonNull(displayManager)
                            .createVirtualDisplay(VIRTUAL_DISPLAY_NAME, fit.width, fit.height, fit.dpi, mHostSurface,
                                                  VIRTUAL_DISPLAY_FLAGS);
    }
    else
    {
      mVirtualDisplay.setSurface(mHostSurface);
      mVirtualDisplay.resize(fit.width, fit.height, fit.dpi);
    }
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
    mPresentation.setVisibleArea(mVisibleArea);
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
