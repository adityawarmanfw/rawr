# Vendored .CRAW codec (README.md). Always optimized: at -O0 a 12.5 MP frame takes seconds to encode.
function(rawr_craw_library target)
  add_library(${target} STATIC ${ARGN})
  target_compile_features(${target} PRIVATE cxx_std_20)
  target_compile_options(${target} PRIVATE -O3)
  # Hardware CRC32C; the portable fallback is several times slower.
  if(ANDROID AND ANDROID_ABI STREQUAL "arm64-v8a")
    target_compile_options(${target} PRIVATE -march=armv8-a+crc)
  endif()
endfunction()

find_package(Threads REQUIRED)

rawr_craw_library(rawr_craw_encoder
  encoder/src/Encoder.cpp encoder/src/Dense.cpp encoder/src/Noise.cpp encoder/src/Writer.cpp)
add_library(rawr::craw_encoder ALIAS rawr_craw_encoder)
target_include_directories(rawr_craw_encoder PUBLIC encoder/include)
target_link_libraries(rawr_craw_encoder PUBLIC Threads::Threads)

rawr_craw_library(rawr_craw_decoder
  decoder/src/Decoder.cpp decoder/src/Dense.cpp decoder/src/Reader.cpp)
add_library(rawr::craw_decoder ALIAS rawr_craw_decoder)
target_include_directories(rawr_craw_decoder PUBLIC decoder/include)
target_link_libraries(rawr_craw_decoder PUBLIC Threads::Threads)
