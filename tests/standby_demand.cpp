// Host-only regression test for PicoET's real asynchronous request worker.
// Supply a simulated Binder operation. No camera, Android service or headset is needed.
#include "tracking_demand.h"

#include <chrono>
#include <cstdlib>
#include <future>
#include <iostream>

using namespace std::chrono_literals;

static void require(bool ok, const char* message) {
    if (!ok) {
        std::cerr << "FAIL: " << message << '\n';
        std::exit(1);
    }
}

// Use generous deadlines for loaded build machines. This checks ordering and
// ownership. It does not predict the response time of a physical IR illuminator.
static void settled(const TrackingDemand& demand, bool active, unsigned count) {
    const auto deadline = std::chrono::steady_clock::now() + 4s;
    do {
        const auto value = demand.snapshot();
        if (!value.busy && value.wanted == active && value.active == active
                && value.transitions == count && value.result.ok()) return;
        std::this_thread::sleep_for(1ms);
    } while (std::chrono::steady_clock::now() < deadline);
    require(false, "camera request did not reach expected state");
}

int main() {
    // Repeated heartbeat samples with unchanged demand must not accumulate requests.
    unsigned starts = 0, stops = 0;
    TrackingDemand demand([&](bool start) {
        if (start) ++starts;
        else ++stops;
        return TrackingResult{};
    });
    for (unsigned i = 0; i < 50; ++i) {
        for (int j = 0; j < 20; ++j) demand.want(true);
        settled(demand, true, 2 * i + 1);
        for (int j = 0; j < 20; ++j) demand.want(false);
        settled(demand, false, 2 * i + 2);
    }
    demand.stop();
    require(starts == 50 && stops == 50, "unbalanced camera claims");

    // Sleep while the vendor START call is still blocked. A late successful
    // return still needs a matching STOP without a second wake notification.
    std::promise<void> entered, resume;
    auto blocked = resume.get_future();
    auto started = entered.get_future();
    TrackingDemand delayed([&](bool start) {
        if (start) {
            entered.set_value();
            blocked.wait();
        }
        return TrackingResult{};
    });
    delayed.want(true);
    require(started.wait_for(4s) == std::future_status::ready, "worker did not start");
    delayed.want(false);
    resume.set_value();
    settled(delayed, false, 2);
    delayed.stop();

    // Failed STOP keeps the lease active until the upstream retry succeeds.
    unsigned attempts = 0;
    TrackingDemand retry([&](bool start) {
        return !start && ++attempts == 1 ? TrackingResult{1, 0, 0} : TrackingResult{};
    });
    retry.want(true);
    settled(retry, true, 1);
    retry.want(false);
    settled(retry, false, 3);
    retry.stop();
    require(attempts == 2, "STOP retry lost or repeated");

    std::cout << "PASS 50 lease cycles, sleep during START and retry after failed STOP\n";
}
