package app.organicmaps.sdk.car.renderer;

import android.app.Presentation;
import android.content.Context;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.view.Display;
import android.view.Gravity;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.widget.FrameLayout;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LifecycleOwner;
import app.organicmaps.sdk.Framework;
import app.organicmaps.sdk.MapController;
import app.organicmaps.sdk.MapRenderingListener;
import app.organicmaps.sdk.MapView;
import app.organicmaps.sdk.car.R;
import app.organicmaps.sdk.location.LocationHelper;
import app.organicmaps.sdk.util.log.Logger;
import app.organicmaps.sdk.widgets.speedlimit.CombinedSpeedView;
import app.organicmaps.sdk.widgets.speedlimit.CombinedSpeedViewController;
import app.organicmaps.sdk.widgets.speedlimit.Shape;

final class CarPresentation extends Presentation
{
  private static final String TAG = CarPresentation.class.getSimpleName();

  @NonNull
  private final LifecycleOwner mLifecycleOwner;

  @NonNull
  private final LocationHelper mLocationHelper;

  @NonNull
  private final MapRenderingListener mMapRenderingListener;

  @SuppressWarnings("NotNullFieldNotInitialized")
  @NonNull
  private CombinedSpeedViewController mSpeedLimitController;

  @SuppressWarnings("NotNullFieldNotInitialized")
  @NonNull
  private FrameLayout mVisibleAreaContainer;

  @SuppressWarnings("NotNullFieldNotInitialized")
  @NonNull
  private MapController mMapController;

  @SuppressWarnings("NotNullFieldNotInitialized")
  @NonNull
  private MapView mMapView;

  private int mBufferWidth;
  private int mBufferHeight;
  private float mRenderScale = 1f;

  @NonNull
  private final Rect mVisibleArea = new Rect();
  @Nullable
  private CombinedSpeedView mSpeedView;
  private int mSpeedometerHeightPx;
  private int mSpeedometerWidthPx;
  private int mSpeedometerGravity;
  private int mExpectedViewWidth;
  private int mExpectedViewHeight;

  public CarPresentation(@NonNull Context outerContext, @NonNull Display display,
                         @NonNull LifecycleOwner lifecycleOwner, @NonNull LocationHelper locationHelper,
                         @NonNull MapRenderingListener mapRenderingListener)
  {
    super(outerContext, display);
    mLifecycleOwner = lifecycleOwner;
    mLocationHelper = locationHelper;
    mMapRenderingListener = mapRenderingListener;
  }

  @Override
  protected void onCreate(@Nullable Bundle savedInstanceState)
  {
    super.onCreate(savedInstanceState);
    setContentView(R.layout.car_layout);

    mMapView = findViewById(R.id.map_view);
    final MapView mapView = mMapView;
    mapView.addOnLayoutChangeListener(
        (v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> applyBufferSize());
    mSpeedView = findViewById(R.id.speed_limit_view);
    mSpeedLimitController = new CombinedSpeedViewController(mSpeedView);
    final FrameLayout.LayoutParams speedLayout = (FrameLayout.LayoutParams) mSpeedView.getLayoutParams();
    mSpeedometerHeightPx = speedLayout.height;
    mSpeedometerWidthPx = speedLayout.width;
    mSpeedometerGravity = speedLayout.gravity;
    mVisibleAreaContainer = findViewById(R.id.visible_area_container);
    applyVisibleArea();

    mMapController = new MapController(mapView, mLocationHelper, mMapRenderingListener, null, false);
    mapView.getHolder().addCallback(new SurfaceHolder.Callback() {
      @Override
      public void surfaceChanged(@NonNull SurfaceHolder holder, int format, int width, int height)
      {
        Logger.i(TAG, "GL buffer " + width + "x" + height + " view " + mMapView.getWidth() + "x" + mMapView.getHeight()
                          + " requested " + mBufferWidth + "x" + mBufferHeight);
        mMapController.updateMyPositionRoutingOffset(0);
      }

      @Override
      public void surfaceCreated(@NonNull SurfaceHolder holder)
      {
        limitFrameRate(holder.getSurface());
        mMapController.updateMyPositionRoutingOffset(0);
      }

      @Override
      public void surfaceDestroyed(@NonNull SurfaceHolder holder)
      {}
    });
  }

  void startPresenting()
  {
    if (isShowing())
      return;

    show();
    mMapController.onStart(mLifecycleOwner);
    mMapController.updateMyPositionRoutingOffset(0);
  }

  void stopPresenting()
  {
    if (!isShowing())
      return;

    mMapController.onPause(mLifecycleOwner);
    mMapController.onStop(mLifecycleOwner);
    dismiss();
  }

  void setCurrentSpeed(int speed, @NonNull String units)
  {
    mSpeedLimitController.setUnits(units);
    mSpeedLimitController.setSpeed(speed);
  }

  void setSpeedLimit(@Nullable Integer speedLimit)
  {
    mSpeedLimitController.setSpeedLimit(speedLimit);
  }

  void setSpeedLimitSignType(@Framework.SpeedLimitSignType int type)
  {
    mSpeedLimitController.setShape(type == Framework.SpeedLimitSignType.MUTCD ? Shape.Square : Shape.Circle);
  }

  void setAlertForced(boolean alertForced)
  {
    mSpeedLimitController.setAlertForced(alertForced);
  }

  void applyFrame(@NonNull CarSurfaceBudget.Frame frame)
  {
    if (mMapView == null)
      return;
    final FrameLayout.LayoutParams mapLayout = new FrameLayout.LayoutParams(
        Math.max(1, CarSurfaceBudget.width(frame.mapHost)), Math.max(1, CarSurfaceBudget.height(frame.mapHost)));
    mapLayout.leftMargin = frame.mapHost.left;
    mapLayout.topMargin = frame.mapHost.top;
    mapLayout.gravity = Gravity.NO_GRAVITY;
    mMapView.setLayoutParams(mapLayout);
    applySpeedFrame(frame);
    mExpectedViewWidth = CarSurfaceBudget.width(frame.mapHost);
    mExpectedViewHeight = CarSurfaceBudget.height(frame.mapHost);
    setBufferSize(frame.bufferWidth, frame.bufferHeight);
  }

  void setBufferSize(int bufferWidth, int bufferHeight)
  {
    mBufferWidth = Math.max(bufferWidth, 1);
    mBufferHeight = Math.max(bufferHeight, 1);
    final int viewW = mMapView != null ? mMapView.getWidth() : 0;
    final int viewH = mMapView != null ? mMapView.getHeight() : 0;
    mRenderScale = viewW > 0 ? mBufferWidth / (float) viewW : 1f;
    Logger.i(TAG, "Requested buffer " + mBufferWidth + "x" + mBufferHeight + " view " + viewW + "x" + viewH + " scale "
                      + mRenderScale);
    applyBufferSize();
  }

  private void applyBufferSize()
  {
    if (mMapView == null || mBufferWidth <= 0 || mBufferHeight <= 0)
      return;
    final int viewW = mMapView.getWidth();
    final int viewH = mMapView.getHeight();
    if (viewW <= 0 || viewH <= 0 || (mExpectedViewWidth > 0 && viewW != mExpectedViewWidth)
        || (mExpectedViewHeight > 0 && viewH != mExpectedViewHeight))
    {
      mMapView.post(this::applyBufferSize);
      return;
    }
    // The buffer matches the map view's aspect. setFixedSize only shrinks it; the view scales it uniformly.
    final Rect frame = mMapView.getHolder().getSurfaceFrame();
    if (frame.width() == mBufferWidth && frame.height() == mBufferHeight)
      return;
    final float bufferAspect = mBufferWidth / (float) mBufferHeight;
    final float viewAspect = viewW / (float) viewH;
    Logger.i(TAG, "setFixedSize " + mBufferWidth + "x" + mBufferHeight + " aspect " + bufferAspect + " view " + viewW
                      + "x" + viewH + " aspect " + viewAspect);
    mMapView.getHolder().setFixedSize(mBufferWidth, mBufferHeight);
  }

  void setVisibleArea(@NonNull Rect visibleArea)
  {
    mVisibleArea.set(visibleArea);
    applyVisibleArea();
  }

  private void applyVisibleArea()
  {
    // The map surface stays the full virtual display. This container only places the speed widget
    // inside the head unit's visible area. The engine receives that rect as an inset.
    if (CarSurfaceBudget.isEmpty(mVisibleArea))
      return;

    final FrameLayout.LayoutParams layoutParams =
        new FrameLayout.LayoutParams(mVisibleArea.right - mVisibleArea.left, mVisibleArea.bottom - mVisibleArea.top);
    layoutParams.leftMargin = mVisibleArea.left;
    layoutParams.topMargin = mVisibleArea.top;
    layoutParams.gravity = Gravity.NO_GRAVITY;
    mVisibleAreaContainer.setLayoutParams(layoutParams);
  }

  private void applySpeedFrame(@NonNull CarSurfaceBudget.Frame frame)
  {
    if (mSpeedView == null)
      return;
    final FrameLayout.LayoutParams layoutParams = (FrameLayout.LayoutParams) mSpeedView.getLayoutParams();
    if (!CarSurfaceBudget.isEmpty(frame.speedHost))
    {
      // Inside the visible-area container, so host buttons stay outside this rect.
      layoutParams.width = Math.max(1, CarSurfaceBudget.width(frame.speedHost));
      layoutParams.height = Math.max(1, CarSurfaceBudget.height(frame.speedHost));
      layoutParams.leftMargin = frame.speedHost.left - mVisibleArea.left;
      layoutParams.topMargin = frame.speedHost.top - mVisibleArea.top;
      layoutParams.gravity = Gravity.NO_GRAVITY;
    }
    else
    {
      layoutParams.width = mSpeedometerWidthPx;
      layoutParams.height = mSpeedometerHeightPx;
      layoutParams.leftMargin = 0;
      layoutParams.topMargin = 0;
      layoutParams.gravity = mSpeedometerGravity;
    }
    mSpeedView.setLayoutParams(layoutParams);
  }

  private static void limitFrameRate(@NonNull Surface surface)
  {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R)
      return;
    surface.setFrameRate(CarSurfaceBudget.FRAME_RATE_HZ, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT);
  }

  void destroy()
  {
    if (isShowing())
    {
      mMapController.onPause(mLifecycleOwner);
      mMapController.onStop(mLifecycleOwner);
    }
    mMapController.onDestroy(mLifecycleOwner);
    dismiss();
  }
}
