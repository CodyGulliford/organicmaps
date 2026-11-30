package app.organicmaps.sdk.car.renderer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CarSurfaceBudgetTest
{
  @Test
  public void smallHostSurfaceIsUnchanged()
  {
    final CarSurfaceBudget.Fit fit = CarSurfaceBudget.fit(800, 480, 160);

    assertEquals(800, fit.width);
    assertEquals(480, fit.height);
    assertEquals(160, fit.dpi);
    assertEquals(1f, fit.inputScale, 0f);
  }

  @Test
  public void wideHeadUnitIsCappedOnTheLongEdgeAndDpi()
  {
    // 1920x720 at a phone-like 480 dpi is a common Android Auto surface on a recent Galaxy.
    final CarSurfaceBudget.Fit fit = CarSurfaceBudget.fit(1920, 720, 480);

    assertEquals(1280, fit.width);
    assertEquals(480, fit.height);
    assertEquals(1.5f, fit.inputScale, 0.001f);
    // 480 / 1.5 = 320, then clamped to the car maximum.
    assertEquals(CarSurfaceBudget.MAX_DPI, fit.dpi);
    assertTrue(fit.width <= CarSurfaceBudget.MAX_LONG_EDGE_PX);
  }

  @Test
  public void downscaleDoesNotDropBelowMinimumDpi()
  {
    final CarSurfaceBudget.Fit fit = CarSurfaceBudget.fit(1920, 1080, 160);

    assertEquals(1280, fit.width);
    assertEquals(720, fit.height);
    assertEquals(CarSurfaceBudget.MIN_DPI, fit.dpi);
  }

  @Test
  public void missingDpiUsesMinimum()
  {
    final CarSurfaceBudget.Fit fit = CarSurfaceBudget.fit(640, 480, 0);

    assertEquals(CarSurfaceBudget.MIN_DPI, fit.dpi);
    assertEquals(1f, fit.inputScale, 0f);
  }

  @Test
  public void gesturesUseHostPixelsDividedByTheScale()
  {
    assertEquals(100f, CarSurfaceBudget.toRender(150f, 1.5f), 0.001f);
    assertEquals(40f, CarSurfaceBudget.toRender(40f, 1f), 0f);
  }
}
