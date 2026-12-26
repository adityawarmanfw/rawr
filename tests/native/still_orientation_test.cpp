#include <cassert>
#include <iostream>

#include "geometry/OrientationTransform.h"

using rawrcam::geometry::stillQuarterTurns;

int main() {
    // Back camera mounted at 90 degrees.
    assert(stillQuarterTurns(90, 0, false) == 1u);
    assert(stillQuarterTurns(90, 90, false) == 0u);
    assert(stillQuarterTurns(90, 270, false) == 2u);
    // Front camera mounted at 270 degrees, in portrait and both landscape directions.
    assert(stillQuarterTurns(270, 0, true) == 3u);
    assert(stillQuarterTurns(270, 90, true) == 0u);   // was 2 (photo tagged upside down)
    assert(stillQuarterTurns(270, 270, true) == 2u);  // was 0
    assert(stillQuarterTurns(270, 180, true) == 1u);
    assert(stillQuarterTurns(270, -90, true) == stillQuarterTurns(270, 270, true));
    std::cout << "still_orientation_test passed\n";
    return 0;
}
