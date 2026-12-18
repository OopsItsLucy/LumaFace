// Android emulator fixture only. Exercises the original PTJIPC5 producer; no PICO service.
#include "ptj_source.h"
#include <cstdio>
#include <cstdlib>
#include <vector>
#include <dlfcn.h>
#include <time.h>
#include <unistd.h>
#include <string>
#include <algorithm>
int main(int argc, char **argv) {
    if (argc != 4)
        return 10;
    std::string root = argv[1];
    void *so = dlopen((root + "/libptj_source.so").c_str(), RTLD_NOW | RTLD_LOCAL);
    if (!so) {
        fprintf(stderr, "lib %s\n", dlerror());
        return 2;
    }
#define FN(x)                                                                                      \
    auto x##_f = reinterpret_cast<decltype(&x)>(dlsym(so, #x));                                    \
    if (!x##_f) {                                                                                  \
        fprintf(stderr, "symbol %s\n", #x);                                                        \
        return 3;                                                                                  \
    }
    FN(ptj_start);
    FN(ptj_session_id);
    FN(ptj_submit_stream);
    FN(ptj_stop);
    FN(ptj_destroy);
    PTJSource *s = nullptr;
    auto f = fopen(argv[2], "rb");
    if (!f)
        return 5;
    fseek(f, 0, SEEK_END);
    size_t frames = ftell(f) / PTJ_PIXELS;
    if (frames != 72 && frames != 17 * 12) {
        fclose(f);
        return 7;
    }
    rewind(f);
    std::vector<uint8_t> pixels(frames * PTJ_PIXELS);
    if (fread(pixels.data(), PTJ_PIXELS, frames, f) != frames)
        return 6;
    fclose(f);
    int rc = ptj_start_f(nullptr, &s);
    if (rc || !s) {
        fprintf(stderr, "start %d\n", rc);
        return 4;
    }
    auto time_ns = []() {
        timespec t;
        clock_gettime(CLOCK_MONOTONIC, &t);
        return 1000000000ULL * t.tv_sec + t.tv_nsec;
    };
    PTJMeta meta{};
    meta.session_id = ptj_session_id_f(s);
    meta.flags = PTJ_REPLAY;
    int count[8]{}, start = 0;
    uint64_t base = time_ns();
    for (int i = 1; i <= atoi(argv[3]); ++i) {
        uint64_t now = time_ns();
        meta.raw_identity = meta.source_seq = i;
        meta.mouth_sensor_ns = meta.sensor_ns = meta.vendor_ns = meta.eye0_sensor_ns =
            meta.eye1_sensor_ns = now;
        size_t idx = start ? size_t(i - start) % frames : 0;
        if (frames == 17 * 12) {
            FILE *f = fopen("/data/user/0/dev.pico.lumaface/files/target", "rb");
            static int prev = 0;
            if (f) {
                int k = fgetc(f);
                if (k >= 0 && k < 34)
                    prev = k;
                fclose(f);
            }
            // The second pass uses four variants that were never used in calibration.
            idx = prev < 17 ? prev * 12 + i % 8 : (prev - 17) * 12 + 8 + i % 4;
        }
        int result =
            ptj_submit_stream_f(s, PTJ_MOUTH, pixels.data() + PTJ_PIXELS * idx, 400, &meta);
        if (result >= 0 && result < 8)
            ++count[result];
        if (result == PTJ_ACCEPTED && !start)
            start = i;
        if (i % 180 == 0) {
            printf("i=%d ok=%d idle=%d full=%d stopped=%d\n", i, count[0], count[1], count[4],
                   count[5]);
            fflush(stdout);
        }
        if (result == PTJ_STOPPED || access((root + "/finish").c_str(), F_OK) == 0)
            break;
        uint64_t target = base + (uint64_t)i * 1000000000ULL / 90;
        timespec t{static_cast<time_t>(target / 1000000000ULL),
                   static_cast<long>(target % 1000000000ULL)};
        clock_nanosleep(CLOCK_MONOTONIC, TIMER_ABSTIME, &t, nullptr);
    }
    ptj_stop_f(s);
    ptj_destroy_f(s);
    printf("accepted=%d idle=%d duplicate=%d busy=%d full=%d stopped=%d session=%d invalid=%d\n",
           count[0], count[1], count[2], count[3], count[4], count[5], count[6], count[7]);
    return count[0] > 0 ? 0 : 1;
}
