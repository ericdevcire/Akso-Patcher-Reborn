// Cab IR for Akso: direct FIR on 16-sample blocks, float32, 48 kHz.
// The coefficients come from outils/nam2akso.py, which applies the gain law
// of the NAM plugin (-18 dB, x 48000 / IR rate) as NeuralAmpModelerPlugin
// (MIT License, Copyright (c) 2022-2023 Steven Atkinson).
#ifndef NAM_CAB_H
#define NAM_CAB_H

#include <string.h>

namespace nam_cab {

static const int kBlock = 16;

// h: n taps (n multiple of 4, <= N). buf: N - 1 + kBlock floats of history.
template <int N>
struct Fir {
  float h[N];
  float buf[N - 1 + kBlock];
  int n;
  void init(const float* coefs, int count) {
    n = count > N ? N : count;
    n = (n + 3) & ~3;
    if (n > N) n = N;
    for (int i = 0; i < n; i++) h[i] = i < count ? coefs[i] : 0.0f;
    memset(buf, 0, sizeof(buf));
  }
  // y[f] = sum_k h[k] * x[t - k]; the newest block lives at buf[N-1 .. N-1+15].
  void process(float* x) {
    float* nb = buf + N - 1;
    memcpy(nb, x, sizeof(float) * kBlock);
    float a0 = 0, a1 = 0, a2 = 0, a3 = 0, a4 = 0, a5 = 0, a6 = 0, a7 = 0;
    float a8 = 0, a9 = 0, a10 = 0, a11 = 0, a12 = 0, a13 = 0, a14 = 0, a15 = 0;
    const float* __restrict hp = h;
    const float* __restrict p = nb;  // x[t - k] for f = 0 at tap k is p[-k]
    for (int k = 0; k < n; k++, p--) {
      const float c = hp[k];
      a0 += c * p[0]; a1 += c * p[1]; a2 += c * p[2]; a3 += c * p[3];
      a4 += c * p[4]; a5 += c * p[5]; a6 += c * p[6]; a7 += c * p[7];
      a8 += c * p[8]; a9 += c * p[9]; a10 += c * p[10]; a11 += c * p[11];
      a12 += c * p[12]; a13 += c * p[13]; a14 += c * p[14]; a15 += c * p[15];
    }
    x[0] = a0; x[1] = a1; x[2] = a2; x[3] = a3; x[4] = a4; x[5] = a5; x[6] = a6; x[7] = a7;
    x[8] = a8; x[9] = a9; x[10] = a10; x[11] = a11; x[12] = a12; x[13] = a13; x[14] = a14; x[15] = a15;
    memmove(buf, buf + kBlock, sizeof(float) * (N - 1));
  }
};

}  // namespace nam_cab

#endif
