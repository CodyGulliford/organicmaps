package app.organicmaps.sdk.car.renderer;

import android.graphics.Rect;
import androidx.annotation.CallSuper;
import androidx.annotation.NonNull;
import androidx.car.app.CarContext;
import androidx.car.app.SurfaceCallback;
import app.organicmaps.sdk.Framework;
import app.organicmaps.sdk.Map;
import app.organicmaps.sdk.util.Config;
import app.organicmaps.sdk.util.concurrency.UiThread;
import app.organicmaps.sdk.util.log.Logger;

abstract class SurfaceCallbackBase implements SurfaceCallback
{
  @NonNull
  private final String TAG;

  @NonNull
  protected final CarContext mCarContext;

  @NonNull
  protected Rect mVisibleArea = new Rect();

  /** Host pixels per rendered pixel. Gestures arrive in host-surface pixels. */
  private float mInputScale = 1f;

  public SurfaceCallbackBase(@NonNull CarContext carContext)
  {
    TAG = getClass().getSimpleName();
    mCarContext = carContext;
  }

  void setInputScale(float hostPixelsPerRenderPixel)
  {
    mInputScale = hostPixelsPerRenderPixel > 0f ? hostPixelsPerRenderPixel : 1f;
  }

  @NonNull
  Rect scaleToRender(@NonNull Rect host)
  {
    return CarSurfaceBudget.toRender(host, mInputScale);
  }

  private float scaleToRender(float hostPx)
  {
    return CarSurfaceBudget.toRender(hostPx, mInputScale);
  }

  @CallSuper
  @Override
  public void onVisibleAreaChanged(@NonNull Rect visibleArea)
  {
    Logger.d(TAG, "Visible area changed. visibleArea: " + visibleArea);
    mVisibleArea = visibleArea;

    if (!mVisibleArea.isEmpty())
      UiThread.runLater(()
                            -> Framework.nativeSetVisibleRect(mVisibleArea.left, mVisibleArea.top, mVisibleArea.right,
                                                              mVisibleArea.bottom));
  }

  @CallSuper
  @Override
  public void onStableAreaChanged(@NonNull Rect stableArea)
  {
    Logger.d(TAG, "Stable area changed. stableArea: " + stableArea);

    if (!mVisibleArea.isEmpty())
      UiThread.runLater(()
                            -> Framework.nativeSetVisibleRect(mVisibleArea.left, mVisibleArea.top, mVisibleArea.right,
                                                              mVisibleArea.bottom));
    else if (!stableArea.isEmpty())
      UiThread.runLater(
          () -> Framework.nativeSetVisibleRect(stableArea.left, stableArea.top, stableArea.right, stableArea.bottom));
  }

  @Override
  public void onScroll(float distanceX, float distanceY)
  {
    Map.onScroll(scaleToRender(distanceX), scaleToRender(distanceY));
  }

  @Override
  public void onFling(float velocityX, float velocityY)
  {
    // TODO: Implement fling in the native code.
  }

  @Override
  public void onScale(float focusX, float focusY, float scaleFactor)
  {
    float x = scaleToRender(focusX);
    float y = scaleToRender(focusY);

    if (!mVisibleArea.isEmpty())
    {
      // If a focal point value is negative, use the center point of the visible area.
      // The visible area is already in rendered pixels.
      if (focusX < 0)
        x = mVisibleArea.centerX();
      if (focusY < 0)
        y = mVisibleArea.centerY();
    }

    final boolean animated = Float.compare(scaleFactor, 2f) == 0;

    Map.onScale(scaleFactor, x, y, animated);
  }

  @Override
  public void onClick(float x, float y)
  {
    // The host already counts this tap as map interaction and shows the hidden map controls.
    // Place selection is a separate choice and is off unless the setting says otherwise.
    if (!Config.isAndroidAutoMapPointSelectionEnabled())
      return;
    // A second tap hides the route prompt. It must not reach the place selector, which would open it again.
    if (CarMapClick.consume())
      return;
    Map.onClick(scaleToRender(x), scaleToRender(y));
  }
}
