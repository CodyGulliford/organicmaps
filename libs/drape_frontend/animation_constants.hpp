#pragma once

#include <chrono>

namespace df
{
using AnimationClock = std::chrono::steady_clock;

double constexpr kMaxAnimationTimeSec = 1.2;
double constexpr kStepAnimationTimeSec = 0.16;
double constexpr kCameraAnimationTimeSec = 0.20;
// Arrow follow stays short so a 60 fps render can glide between fixes without trailing the GPS.
double constexpr kArrowFollowAnimationTimeSec = 0.05;
double constexpr kAutoZoomAnimationTimeSec = 0.25;
double constexpr kOverlayFadeTimeSec = 0.25;
}  // namespace df
