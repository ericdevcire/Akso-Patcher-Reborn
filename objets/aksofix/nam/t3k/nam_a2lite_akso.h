// tone-3000/embedded A2-Lite engine (Cortex-M7, 16-frame blocks), compiled
// inside an Akso patch (C++11). MIT licence: see LICENSE in this folder.
#ifndef NAM_A2LITE_AKSO_H
#define NAM_A2LITE_AKSO_H
#define NAM_A2LITE_MAX_BUFFER_SIZE 16
#define restrict __restrict
#pragma GCC push_options
extern "C" {
#include "nam_a2lite.c"
}
#pragma GCC pop_options
#undef restrict
#endif
