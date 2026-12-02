package app.organicmaps.sdk.car.renderer;

import static org.junit.Assert.assertEquals;

import app.organicmaps.sdk.display.CarSurfaceMetrics;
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
  public void wideHeadUnitKeepsHostPixelsAndDpi()
  {
    // 1920x720 at a phone-like 480 dpi is a common Android Auto surface on a recent Galaxy.
    final CarSurfaceBudget.Fit fit = CarSurfaceBudget.fit(1920, 720, 480);

    assertEquals(1920, fit.width);
    assertEquals(720, fit.height);
    assertEquals(480, fit.dpi);
    assertEquals(1f, fit.inputScale, 0f);
    assertEquals(480, CarSurfaceMetrics.hostDpiOr(160));
  }

  @Test
  public void fullHdSurfaceIsNotDownscaled()
  {
    final CarSurfaceBudget.Fit fit = CarSurfaceBudget.fit(1920, 1080, 160);

    assertEquals(1920, fit.width);
    assertEquals(1080, fit.height);
    assertEquals(160, fit.dpi);
    assertEquals(1f, fit.inputScale, 0f);
  }

  @Test
  public void missingDpiUsesMinimum()
  {
    final CarSurfaceBudget.Fit fit = CarSurfaceBudget.fit(640, 480, 0);

    assertEquals(640, fit.width);
    assertEquals(480, fit.height);
    assertEquals(CarSurfaceBudget.MIN_DPI, fit.dpi);
    assertEquals(1f, fit.inputScale, 0f);
  }

  @Test
  public void gesturesStayInHostPixels()
  {
    assertEquals(150f, CarSurfaceBudget.toRender(150f, 1f), 0f);
    assertEquals(40f, CarSurfaceBudget.toRender(40f, 1f), 0f);
  }
}
