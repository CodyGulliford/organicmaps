package app.organicmaps.sdk.car.renderer;

import static org.junit.Assert.assertEquals;

import android.graphics.Rect;
import app.organicmaps.sdk.display.CarSurfaceMetrics;
import org.junit.Test;

public class CarSurfaceBudgetTest
{
  @Test
  public void smallHostSurfaceIsUnchanged()
  {
    final CarSurfaceBudget.Fit fit = CarSurfaceBudget.fit(800, 480, 160);

    assertEquals(800, fit.hostWidth);
    assertEquals(480, fit.hostHeight);
    assertEquals(800, fit.bufferWidth);
    assertEquals(480, fit.bufferHeight);
    assertEquals(160, fit.dpi);
    assertEquals(1f, fit.inputScale, 0f);
  }

  @Test
  public void wideHeadUnitKeepsHostPixelsAndCapsEngineDpi()
  {
    // 1920x720 at a phone-like 480 dpi is a common Android Auto surface on a recent Galaxy.
    final CarSurfaceBudget.Fit fit = CarSurfaceBudget.fit(1920, 720, 480);

    assertEquals(1920, fit.hostWidth);
    assertEquals(720, fit.hostHeight);
    assertEquals(1920, fit.bufferWidth);
    assertEquals(720, fit.bufferHeight);
    assertEquals(CarSurfaceBudget.MAX_ENGINE_DPI, fit.dpi);
    assertEquals(1f, fit.inputScale, 0f);
    assertEquals(CarSurfaceBudget.MAX_ENGINE_DPI, CarSurfaceMetrics.hostDpiOr(160));
  }

  @Test
  public void reducedQualityShrinksOnlyTheBuffer()
  {
    final CarSurfaceBudget.Fit fit = CarSurfaceBudget.fit(1920, 720, 480, true);

    assertEquals(1920, fit.hostWidth);
    assertEquals(720, fit.hostHeight);
    assertEquals(1440, fit.bufferWidth);
    assertEquals(540, fit.bufferHeight);
    assertEquals(CarSurfaceBudget.MAX_ENGINE_DPI, fit.dpi);
    assertEquals(1920f / 1440f, fit.inputScale, 0.001f);
  }

  @Test
  public void fullHdSurfaceIsNotDownscaled()
  {
    final CarSurfaceBudget.Fit fit = CarSurfaceBudget.fit(1920, 1080, 160);

    assertEquals(1920, fit.bufferWidth);
    assertEquals(1080, fit.bufferHeight);
    assertEquals(160, fit.dpi);
    assertEquals(1f, fit.inputScale, 0f);
  }

  @Test
  public void missingDpiUsesMinimum()
  {
    final CarSurfaceBudget.Fit fit = CarSurfaceBudget.fit(640, 480, 0);

    assertEquals(640, fit.bufferWidth);
    assertEquals(480, fit.bufferHeight);
    assertEquals(CarSurfaceBudget.MIN_DPI, fit.dpi);
    assertEquals(1f, fit.inputScale, 0f);
  }

  @Test
  public void gesturesStayInHostPixelsWhenFullQuality()
  {
    assertEquals(150f, CarSurfaceBudget.toRender(150f, 1f), 0f);
    assertEquals(40f, CarSurfaceBudget.toRender(40f, 1f), 0f);
  }

  @Test
  public void visibleRectThatDoesNotFitBecomesTheFullBuffer()
  {
    // A host-sized rect left over after the buffer shrank must not anchor the map off-screen.
    final Rect clamped = CarSurfaceBudget.clampVisible(CarSurfaceBudget.rect(0, 0, 1920, 720), 1440, 540);

    assertRect(clamped, 0, 0, 1440, 540);
  }

  @Test
  public void visibleInsetIsClampedInsideTheBuffer()
  {
    final Rect clamped = CarSurfaceBudget.clampVisible(CarSurfaceBudget.rect(-20, 10, 1500, 500), 1440, 540);

    assertRect(clamped, 0, 10, 1440, 500);
  }

  @Test
  public void emptyVisibleRectUsesTheFullBuffer()
  {
    final Rect clamped = CarSurfaceBudget.clampVisible(CarSurfaceBudget.rect(10, 10, 11, 11), 800, 480);

    assertRect(clamped, 0, 0, 800, 480);
  }

  @Test
  public void viewportAspectFollowsTheSurface()
  {
    assertSurfaceAspect(800, 480, 160);
    assertSurfaceAspect(1920, 720, 240);
    assertSurfaceAspect(1280, 720, 160);
    assertSurfaceAspect(600, 720, 160);
    assertSurfaceAspect(720, 1280, 320);
  }

  @Test
  public void wideSurfaceSplitsTheSpeedometerBesideTheMap()
  {
    final CarSurfaceBudget.Frame frame = CarSurfaceBudget.frame(1920, 720, 480, false, true, null);

    assertEquals(true, frame.speedBesideMap);
    assertRect(frame.speedHost, 0, 0, 960, 720);
    assertRect(frame.mapHost, 960, 0, 1920, 720);
    assertEquals(960f / 720f, frame.aspect, 0.001f);
    assertEquals(frame.aspect, frame.bufferWidth / (float) frame.bufferHeight, 0.001f);
    assertRect(frame.viewport, 0, 0, 960, 720);
    assertRect(frame.visibleViewport, 0, 0, 960, 720);
    assertAnchorInside(frame);
  }

  @Test
  public void narrowSplitStacksTheSpeedometerAboveTheMap()
  {
    final CarSurfaceBudget.Frame frame = CarSurfaceBudget.frame(600, 720, 160, false, true, null);

    assertEquals(false, frame.speedBesideMap);
    assertRect(frame.speedHost, 0, 0, 600, 360);
    assertRect(frame.mapHost, 0, 360, 600, 720);
    assertEquals(600f / 360f, frame.aspect, 0.001f);
    assertRect(frame.viewport, 0, 0, 600, 360);
    assertAnchorInside(frame);
  }

  @Test
  public void portraitSurfaceStacksTheSpeedometer()
  {
    final CarSurfaceBudget.Frame frame = CarSurfaceBudget.frame(480, 800, 240, false, true, null);

    assertEquals(false, frame.speedBesideMap);
    assertRect(frame.mapHost, 0, 400, 480, 800);
    assertEquals(480f / 400f, frame.aspect, 0.001f);
    assertEquals(1.5f, frame.visualScale, 0.001f);
  }

  @Test
  public void visibleInsetOnAWideScreenUsesThatShape()
  {
    // Coolwalk can hand the map a narrow strip inside a wide surface.
    final CarSurfaceBudget.Frame frame =
        CarSurfaceBudget.frame(1920, 720, 160, false, true, CarSurfaceBudget.rect(0, 0, 600, 720));

    assertEquals(false, frame.speedBesideMap);
    assertRect(frame.mapHost, 0, 360, 600, 720);
    assertEquals(600f / 360f, frame.aspect, 0.001f);
    assertEquals(1920, frame.hostWidth);
    assertEquals(720, frame.hostHeight);
  }

  @Test
  public void reducedQualityKeepsTheMapAspect()
  {
    final CarSurfaceBudget.Frame wide = CarSurfaceBudget.frame(1280, 720, 480, true, false, null);
    final CarSurfaceBudget.Frame narrow = CarSurfaceBudget.frame(600, 720, 160, true, false, null);

    assertEquals(960, wide.bufferWidth);
    assertEquals(540, wide.bufferHeight);
    assertEquals(1280f / 720f, wide.aspect, 0.01f);
    assertEquals(450, narrow.bufferWidth);
    assertEquals(540, narrow.bufferHeight);
    assertEquals(600f / 720f, narrow.aspect, 0.01f);
    assertEquals(narrow.aspect, narrow.bufferWidth / (float) narrow.bufferHeight, 0.02f);
  }

  @Test
  public void resizeDoesNotKeepThePreviousAspect()
  {
    final CarSurfaceBudget.Frame wide = CarSurfaceBudget.frame(1920, 720, 160, false, false, null);
    final CarSurfaceBudget.Frame split = CarSurfaceBudget.frame(600, 720, 160, false, false, null);

    assertEquals(1920f / 720f, wide.aspect, 0.001f);
    assertEquals(600f / 720f, split.aspect, 0.001f);
    assertEquals(600, split.bufferWidth);
    assertEquals(720, split.bufferHeight);
    assertRect(split.viewport, 0, 0, 600, 720);
  }

  private static void assertSurfaceAspect(int width, int height, int dpi)
  {
    final CarSurfaceBudget.Frame frame = CarSurfaceBudget.frame(width, height, dpi, false, false, null);

    assertEquals(width, frame.hostWidth);
    assertEquals(height, frame.hostHeight);
    assertEquals(width, frame.bufferWidth);
    assertEquals(height, frame.bufferHeight);
    assertEquals(width / (float) height, frame.aspect, 0.001f);
    assertEquals(frame.aspect, CarSurfaceBudget.width(frame.mapHost) / (float) CarSurfaceBudget.height(frame.mapHost),
                 0.001f);
    assertRect(frame.viewport, 0, 0, width, height);
    assertRect(frame.mapHost, 0, 0, width, height);
    assertEquals(true, CarSurfaceBudget.isEmpty(frame.speedHost));
    final int capped = Math.max(CarSurfaceBudget.MIN_DPI, Math.min(dpi, CarSurfaceBudget.MAX_ENGINE_DPI));
    assertEquals(capped / 160f, frame.visualScale, 0.001f);
    assertAnchorInside(frame);
  }

  private static void assertRect(Rect rect, int left, int top, int right, int bottom)
  {
    assertEquals(left, rect.left);
    assertEquals(top, rect.top);
    assertEquals(right, rect.right);
    assertEquals(bottom, rect.bottom);
  }

  private static void assertAnchorInside(CarSurfaceBudget.Frame frame)
  {
    assertEquals(CarSurfaceBudget.centerX(frame.visibleViewport), frame.anchorX);
    assertEquals(true, frame.anchorY > frame.visibleViewport.top);
    assertEquals(true, frame.anchorY < frame.visibleViewport.bottom);
  }
}
