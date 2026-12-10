// Processing chain of the NAM plugin around the model, for Akso (float32,
// 16-sample blocks, 48 kHz): noise gate, tone stack, DC blocker and the
// input/output gain rules (calibration, output modes). The cab IR is in nam_cab.h.
//
// Ported from NeuralAmpModelerPlugin (NeuralAmpModeler.cpp, ToneStack.cpp) and
// AudioDSPTools (NoiseGate.cpp, RecursiveLinearFilter.cpp), MIT License,
// Copyright (c) 2022-2023 Steven Atkinson. Permission is hereby granted, free
// of charge, to any person obtaining a copy of this software and associated
// documentation files (the "Software"), to deal in the Software without
// restriction, including without limitation the rights to use, copy, modify,
// merge, publish, distribute, sublicense, and/or sell copies of the Software,
// and to permit persons to whom the Software is furnished to do so, subject to
// the following conditions: the above copyright notice and this permission
// notice shall be included in all copies or substantial portions of the
// Software. THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND.
//
// Difference with the plugin, for the Cortex-M7: single precision instead of double.
#ifndef NAM_AMP_H
#define NAM_AMP_H

#include <math.h>
#include <string.h>

namespace nam_amp {

static const int kBlock = 16;
static const float kFs = 48000.0f;
static const float kPi = 3.14159265358979f;

// log10 for positive normal x, relative error < 1e-6 (no logf in the Akso firmware).
// x = m * 2^e with m in [sqrt(1/2), sqrt(2)); ln(m) = 2 atanh(z), z = (m-1)/(m+1), |z| < 0.172.
static inline float fast_log10(float x) {
  union {
    float f;
    unsigned int i;
  } u;
  u.f = x;
  int e = (int)((u.i >> 23) & 0xff) - 127;
  u.i = (u.i & 0x007fffff) | 0x3f800000;  // m in [1, 2)
  float m = u.f;
  if (m > 1.41421356f) {
    m *= 0.5f;
    e += 1;
  }
  const float z = (m - 1.0f) / (m + 1.0f);
  const float z2 = z * z;
  const float ln_m = 2.0f * z * (1.0f + z2 * (0.33333333f + z2 * (0.2f + z2 * 0.14285714f)));
  return ((float)e * 0.69314718f + ln_m) * 0.43429448f;
}

static inline float db_to_amp(float db) { return powf(10.0f, db * 0.05f); }

// ---- noise gate (AudioDSPTools noise_gate::Trigger + Gain) ----
// Plugin settings: time 0.01 s, ratio 0.1, open 0.005 s, hold 0.01 s, close 0.05 s.
struct Gate {
  float level;     // smoothed power
  float last_gr;   // last gain reduction, "dB" (applied as 10^(gr/10))
  float held;      // time held, s
  bool holding;
  bool fresh;  // first block: start fully closed at this threshold, as the plugin
  float alpha, beta, dt;

  void init() {
    alpha = powf(0.5f, 1.0f / (0.01f * kFs));
    beta = 1.0f - alpha;
    dt = 1.0f / kFs;
    level = 1e-12f;  // MINIMUM_LOUDNESS_POWER (-120 dB)
    held = 0.0f;
    holding = false;
    fresh = true;
    last_gr = 0.0f;
  }
  static inline float gr_of(float level_db, float thr) {
    const float d = level_db - thr;
    return level_db < thr ? -0.1f * d * d : 0.0f;
  }
  static inline float max_gr(float thr) { return gr_of(-120.0f, thr); }

  // x: gate input (after input gain); g: gain to apply to the amp output.
  void process(const float* x, float* g, float thr) {
    const float maxgr = max_gr(thr);
    const float d_open = -maxgr / 0.005f * dt;  // > 0
    const float d_close = maxgr / 0.05f * dt;   // < 0
    if (fresh) {
      last_gr = maxgr;
      fresh = false;
    }
    for (int s = 0; s < kBlock; s++) {
      float lv = alpha * level + beta * (x[s] * x[s]);
      lv = lv < 1e-12f ? 1e-12f : (lv > 1000.0f ? 1000.0f : lv);
      level = lv;
      const float level_db = 10.0f * fast_log10(lv);
      if (holding) {
        last_gr = 0.0f;
        g[s] = 1.0f;
        if (level_db < thr) {
          held += dt;
          if (held >= 0.01f) holding = false;
        } else {
          held = 0.0f;
        }
      } else {
        const float target = gr_of(level_db, thr);
        if (target > last_gr) {
          float dg = 0.5f * (target - last_gr);
          dg = dg < 0.0f ? 0.0f : (dg > d_open ? d_open : dg);
          last_gr += dg;
          if (last_gr >= 0.0f) {
            last_gr = 0.0f;
            holding = true;
            held = 0.0f;
          }
        } else if (target < last_gr) {
          float dg = 0.5f * (target - last_gr);
          dg = dg > 0.0f ? 0.0f : (dg < d_close ? d_close : dg);
          last_gr += dg;
          if (last_gr < maxgr) last_gr = maxgr;
        }
        g[s] = last_gr == 0.0f ? 1.0f : powf(10.0f, last_gr * 0.1f);
      }
    }
  }
};

// ---- biquad (RBJ cookbook, as AudioDSPTools) ----
struct Biquad {
  float b0, b1, b2, a1, a2;  // a1, a2 with the sign used in y += a1*y1 + a2*y2
  float x1, x2, y1, y2;
  void clear() { x1 = x2 = y1 = y2 = 0.0f; }
  void set(float A0, float A1, float A2, float B0, float B1, float B2) {
    b0 = B0 / A0;
    b1 = B1 / A0;
    b2 = B2 / A0;
    a1 = -A1 / A0;
    a2 = -A2 / A0;
  }
  void low_shelf(float f, float q, float gain_db) {
    const float a = powf(10.0f, gain_db / 40.0f), w = 2.0f * kPi * f / kFs;
    const float alpha = sinf(w) / (2.0f * q), c = cosf(w);
    const float ap = a + 1.0f, am = a - 1.0f, r = 2.0f * sqrtf(a) * alpha;
    set(ap + am * c + r, -2.0f * (am + ap * c), ap + am * c - r, a * (ap - am * c + r), 2.0f * a * (am - ap * c),
        a * (ap - am * c - r));
  }
  void high_shelf(float f, float q, float gain_db) {
    const float a = powf(10.0f, gain_db / 40.0f), w = 2.0f * kPi * f / kFs;
    const float alpha = sinf(w) / (2.0f * q), c = cosf(w);
    const float ap = a + 1.0f, am = a - 1.0f, r = 2.0f * sqrtf(a) * alpha;
    set(ap - am * c + r, 2.0f * (am - ap * c), ap - am * c - r, a * (ap + am * c + r), -2.0f * a * (am + ap * c),
        a * (ap + am * c - r));
  }
  void peaking(float f, float q, float gain_db) {
    const float a = powf(10.0f, gain_db / 40.0f), w = 2.0f * kPi * f / kFs;
    const float alpha = sinf(w) / (2.0f * q), c = cosf(w);
    set(1.0f + alpha / a, -2.0f * c, 1.0f - alpha / a, 1.0f + alpha * a, -2.0f * c, 1.0f - alpha * a);
  }
  inline void process(float* x) {
    float X1 = x1, X2 = x2, Y1 = y1, Y2 = y2;
    for (int s = 0; s < kBlock; s++) {
      const float in = x[s];
      float y = b0 * in + b1 * X1 + b2 * X2 + a1 * Y1 + a2 * Y2;
      if (y != y) y = 0.0f;  // NaN guard, as the plugin
      X2 = X1;
      X1 = in;
      Y2 = Y1;
      Y1 = y;
      x[s] = y;
    }
    x1 = X1;
    x2 = X2;
    y1 = Y1;
    y2 = Y2;
  }
};

// ---- tone stack (NAM BasicNamToneStack) ----
struct ToneStack {
  Biquad bass, mid, treble;
  float vb, vm, vt;  // last values (0..10)
  void init() {
    bass.clear();
    mid.clear();
    treble.clear();
    vb = vm = vt = -1.0f;
    set(5.0f, 5.0f, 5.0f);
  }
  void set(float b, float m, float t) {
    if (b != vb) {
      vb = b;
      bass.low_shelf(150.0f, 0.707f, 4.0f * (b - 5.0f));
    }
    if (m != vm) {
      vm = m;
      const float g = 3.0f * (m - 5.0f);
      mid.peaking(425.0f, g < 0.0f ? 1.5f : 0.7f, g);
    }
    if (t != vt) {
      vt = t;
      treble.high_shelf(1800.0f, 0.707f, 2.0f * (t - 5.0f));
    }
  }
  void process(float* x) {
    bass.process(x);
    mid.process(x);
    treble.process(x);
  }
};

// ---- DC blocker (plugin: 5 Hz high-pass, y = a*y1 + a*(x - x1)) ----
struct DcBlock {
  float a, x1, y1;
  void init() {
    const float c = 2.0f * kPi * 5.0f / kFs;
    a = 1.0f / (c + 1.0f);
    x1 = y1 = 0.0f;
  }
  void process(float* x) {
    for (int s = 0; s < kBlock; s++) {
      const float y = a * y1 + a * (x[s] - x1);
      x1 = x[s];
      y1 = y;
      x[s] = y;
    }
  }
};

// ---- gain rules of the plugin (_SetInputGain, _SetOutputGain) ----
// Model metadata: has_* = 0 when the .nam file does not give the value.
struct ModelInfo {
  int has_loudness, has_input_level, has_output_level;
  float loudness, input_level_dbu, output_level_dbu;
};

static inline float input_gain_db(float input_db, bool calibrate, float cal_dbu, const ModelInfo& m) {
  float g = input_db;
  if (calibrate && m.has_input_level) g += cal_dbu - m.input_level_dbu;
  return g;
}

// mode: 0 raw, 1 normalized, 2 calibrated. The IR's -18 dB is in its coefficients (nam/cab).
static inline float output_gain_db(float output_db, int mode, float cal_dbu, const ModelInfo& m) {
  float g = output_db;
  if (mode == 1 && m.has_loudness) g += -18.0f - m.loudness;
  if (mode == 2 && m.has_output_level) g += m.output_level_dbu - cal_dbu;
  return g;
}

}  // namespace nam_amp

#endif
