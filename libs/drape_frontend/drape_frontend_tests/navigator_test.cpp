#include "testing/testing.hpp"

#include "drape_frontend/drape_frontend_tests/visual_params_fixture.hpp"
#include "drape_frontend/navigator.hpp"
#include "drape_frontend/visual_params.hpp"

#include "geometry/screenbase.hpp"

#include "base/math.hpp"

#include <cmath>

namespace navigator_test
{
using df::test_support::VisualParamsFixture;

// -3 -2 -1  0  1  2  3  4  5  6  7  8  9 10 11 12 13 14 15
//
// 7      +-----------------------------------------------+
//        |                                               |
// 6      |                                               |
//        |                                               |
// 5      |                                               |
//        |                                               |
// 4      |  +-----------------------+                    |
//        |  |                       |                    |
// 3      |  |                       |                    |
//        |  |                       |                    |
// 2      |  |                       |                    |
//        |  |                       |                    |
// 1      |  |  a        B<-------b  |                    |
//        |  |                       |                    |
// 0      |  +-----------------------+                    |
//        |                                               |
//-1      +-----------------------------------------------+

UNIT_CLASS_TEST(VisualParamsFixture, Navigator_Scale2Points)
{
  df::Navigator navigator;

  navigator.OnSize(200, 100);
  navigator.SetFromRect(m2::AnyRectD(m2::RectD(0, 0, 8, 4)));

  ScreenBase const & screen = navigator.Screen();
  TEST_EQUAL(screen.ClipRect(), m2::RectD(0, 0, 8, 4), ());

  navigator.StartScale(screen.GtoP(m2::PointD(1, 1)), screen.GtoP(m2::PointD(7, 1)));
  navigator.StopScale(screen.GtoP(m2::PointD(1, 1)), screen.GtoP(m2::PointD(4, 1)));
  TEST_EQUAL(screen.ClipRect(), m2::RectD(-1, -1, 15, 7), ());
}

namespace
{
void CheckNavigator(df::Navigator const & nav)
{
  typedef m2::PointD P;
  m2::RectD clipR = nav.Screen().ClipRect();

  P arr[] = {clipR.LeftTop(), clipR.RightTop(), clipR.RightBottom(), clipR.LeftBottom(), clipR.Center()};

  for (size_t i = 0; i < ARRAY_SIZE(arr); ++i)
  {
    P const & pxP = arr[i];
    P const gP = nav.PtoG(pxP);
    P const pxP2 = nav.GtoP(gP);
    TEST(AlmostEqualAbs(pxP.x, pxP2.x, 0.00001), (pxP.x, pxP2.x));
    TEST(AlmostEqualAbs(pxP.y, pxP2.y, 0.00001), (pxP.y, pxP2.y));
  }
}
}  // namespace

UNIT_CLASS_TEST(VisualParamsFixture, Navigator_G2P_P2G)
{
  df::Navigator navigator;

  // Initialize.
  navigator.OnSize(200, 100);
  m2::PointD center = navigator.Screen().PixelRect().Center();
  navigator.SetFromRect(m2::AnyRectD(m2::RectD(0, 0, 8, 4)));
  TEST_EQUAL(navigator.Screen().ClipRect(), m2::RectD(0, 0, 8, 4), ());

  CheckNavigator(navigator);

  navigator.Scale(center, 3.0);
  CheckNavigator(navigator);

  navigator.Scale(center, 1 / 3.0);
  CheckNavigator(navigator);
}

namespace
{
bool SameSize(m2::RectD const & rect, int width, int height)
{
  return AlmostEqualAbs(rect.SizeX(), static_cast<double>(width), 0.5) &&
         AlmostEqualAbs(rect.SizeY(), static_cast<double>(height), 0.5);
}

void CheckViewModeKeepsSurface(int width, int height)
{
  df::Navigator navigator;
  navigator.OnSize(width, height);
  double const scale = navigator.Screen().GetScale();
  m2::RectD const surface = navigator.Screen().PixelRectIn3d();
  TEST(SameSize(surface, width, height), (surface, width, height));

  int const zooms[] = {16, 17, 18, 17, 16};
  for (int i = 0; i < 20; ++i)
  {
    navigator.SetChasePerspective();
    // The 3D plane is larger than the surface. The viewport must stay the surface.
    TEST(navigator.Screen().isPerspective(), ());
    TEST(SameSize(navigator.Screen().PixelRectIn3d(), width, height), (navigator.Screen().PixelRectIn3d()));
    TEST_GREATER(navigator.Screen().GetWidth(), width, ());
    for (int const zoom : zooms)
    {
      ScreenBase screen = navigator.Screen();
      screen.SetScale(df::GetScreenScale(zoom));
      navigator.SetFromScreen(screen);
      TEST(SameSize(navigator.Screen().PixelRectIn3d(), width, height), (zoom, navigator.Screen().PixelRectIn3d()));
    }
    ScreenBase back = navigator.Screen();
    back.SetScale(scale);
    navigator.SetFromScreen(back);
    navigator.Disable3dMode();
    TEST(!navigator.Screen().isPerspective(), ());
    TEST(SameSize(navigator.Screen().PixelRectIn3d(), width, height), (navigator.Screen().PixelRectIn3d()));
    TEST_ALMOST_EQUAL_ABS(navigator.Screen().GetScale(), scale, 1e-9, ());
    TEST_EQUAL(navigator.Screen().GetWidth(), width, ());
    TEST_EQUAL(navigator.Screen().GetHeight(), height, ());
  }

  navigator.SetChasePerspective();
  int const inflatedW = navigator.Screen().GetWidth();
  int const inflatedH = navigator.Screen().GetHeight();
  TEST_GREATER(inflatedW, width, ());
  navigator.OnSize(inflatedW, inflatedH);
  TEST(SameSize(navigator.Screen().PixelRectIn3d(), width, height), (navigator.Screen().PixelRectIn3d()));
  navigator.Disable3dMode();
  TEST(SameSize(navigator.Screen().PixelRectIn3d(), width, height), (surface));
  TEST_ALMOST_EQUAL_ABS(navigator.Screen().GetScale(), scale, 1e-9, ());
}
}  // namespace

UNIT_CLASS_TEST(VisualParamsFixture, Navigator_ViewModeKeepsSurface_Portrait)
{
  CheckViewModeKeepsSurface(1080, 2340);
}

UNIT_CLASS_TEST(VisualParamsFixture, Navigator_ViewModeKeepsSurface_Landscape)
{
  CheckViewModeKeepsSurface(2340, 1080);
}

UNIT_CLASS_TEST(VisualParamsFixture, Navigator_ViewModeKeepsSurface_Split)
{
  CheckViewModeKeepsSurface(600, 720);
}

}  // namespace navigator_test
