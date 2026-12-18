// LumaFace local-only core, MIT. Linked to the upstream 2.9.0 PTJIPC5 daemon.
// No INET sockets, JPEG, discovery, commands or file export. All calls are
// serialized on the daemon thread. Writes are nonblocking, with one partial
// frame and zero backlog. A stopped consumer releases the demand lease.
#include "core_api.h"
#include "platform.h"
#include <cerrno>
#include <cstdio>
#include <cstring>
#include <new>
#include <sys/socket.h>
#include <sys/stat.h>
#include <sys/un.h>
#include <unistd.h>
#include <poll.h>
#include <cstddef>
#include <memory>

namespace {
constexpr char kName[] = "dev.pico.lumaface.mouth.v1";
constexpr char kData[] = "/data/user_de/0/dev.pico.lumaface";
constexpr char kUid[] = "/data/adb/picoet-enhance/lumaface.uid";
// On-device framing. The Java reader independently validates magic, length,
// pixel count and times. The packet never enters the network transport.
struct Header {
    char magic[4];
    uint16_t version, length;
    uint32_t bytes, epoch;
    uint64_t session, sequence, sensorNs, copyNs;
};
static_assert(sizeof(Header) == 48);
static_assert(__BYTE_ORDER__ == __ORDER_LITTLE_ENDIAN__);
// Require all three identities to agree before sending a single pixel.
// Check the kernel peer, the installed app directory and the pairing file.
static bool verified(int fd) {
    ucred cred{};
    socklen_t len = sizeof(cred);
    if (getsockopt(fd, SOL_SOCKET, SO_PEERCRED, &cred, &len) != 0 || len != sizeof(cred))
        return false;
    struct stat s {};
    if (lstat(kData, &s) || !S_ISDIR(s.st_mode) || s.st_uid != cred.uid || cred.uid < 10000 ||
        cred.uid >= 20000)
        return false;
    if (lstat(kUid, &s) || !S_ISREG(s.st_mode) || s.st_uid != 0 || (s.st_mode & 0022))
        return false;
    FILE *f = fopen(kUid, "re");
    if (!f)
        return false;
    unsigned allowed = 0;
    const bool match = fscanf(f, "%u", &allowed) == 1 && cred.uid == allowed;
    fclose(f);
    return match;
}
} // namespace

struct PTJSource {
    int fd = -1;
    bool mouth = false, bound = false;
    uint64_t serial = 0, next = 0, started = 0, checkUid = 0;
    size_t pending = 0;
    std::unique_ptr<uint8_t[]> buffer;
    static constexpr size_t total = sizeof(Header) + PTJ_PIXELS;
    PTJStats stats{};
    CoreBorrowStats borrow{};
    void disconnect() {
        if (fd >= 0) {
            close(fd);
            fd = -1;
        }
        if (buffer && (stats.connected || pending))
            memset(buffer.get(), 0, total);
        stats.connected = 0;
        pending = 0;
    }
    ~PTJSource() { disconnect(); }
    // Retain at most one partially written frame. A stalled reader has 80 ms
    // to finish before the connection and the demand lease are released.
    void deliver(uint64_t now) {
        if (fd < 0 || !pending)
            return;
        if (now > started + 80000000ULL) {
            ++stats.send_timeouts;
            disconnect();
            return;
        }
        ssize_t sent =
            send(fd, buffer.get() + total - pending, pending, MSG_DONTWAIT | MSG_NOSIGNAL);
        if (sent < 0 && (errno == EAGAIN || errno == EINTR))
            return;
        if (sent <= 0) {
            ++stats.send_errors;
            disconnect();
            return;
        }
        pending -= static_cast<size_t>(sent);
        if (!pending) {
            ++stats.sent_packets;
            ++stats.sent_sources;
            stats.sent_payload_bytes += PTJ_PIXELS;
            stats.last_sent_seq = borrow.last_completed_seq;
        }
    }
    // A zero subscription makes the upstream shim skip the image copy.
    // Recheck the app UID while connected so uninstalling also revokes access.
    uint64_t pollClient() {
        if (!mouth || !bound || !stats.running)
            return 0;
        const uint64_t now = ipc::mono_ns();
        if (fd < 0) {
            if (now < next)
                return 0;
            next = now + 350000000ULL;
            sockaddr_un addr{};
            addr.sun_family = AF_UNIX;
            memcpy(addr.sun_path + 1, kName, sizeof(kName) - 1);
            fd = socket(AF_UNIX, SOCK_STREAM | SOCK_CLOEXEC | SOCK_NONBLOCK, 0);
            if (fd < 0)
                return 0;
            const int size = 256 * 1024;
            setsockopt(fd, SOL_SOCKET, SO_SNDBUF, &size, sizeof(size));
            if (connect(fd, reinterpret_cast<sockaddr *>(&addr),
                        static_cast<socklen_t>(offsetof(sockaddr_un, sun_path) + sizeof(kName))) !=
                    0 ||
                !verified(fd)) {
                disconnect();
                return 0;
            }
            checkUid = now + 1000000000ULL;
            ++stats.connections;
            stats.connected = 1;
            if (++serial == 0)
                ++serial;
        }
        // Never process commands from the consumer.
        pollfd p{fd, POLLIN, 0};
        if (poll(&p, 1, 0) > 0 && p.revents) {
            disconnect();
            return 0;
        }
        if (now >= checkUid) {
            checkUid = now + 1000000000ULL;
            if (!verified(fd)) {
                disconnect();
                return 0;
            }
        }
        deliver(now);
        return fd >= 0 ? serial : 0;
    }
};

extern "C" {
int core_ptj_start_with_results(const PTJConfig *cfg, PTJSource **out, bool) {
    if (!cfg || !out)
        return -1;
    auto s = new (std::nothrow) PTJSource();
    if (!s)
        return -1;
    s->mouth = cfg->reserved == PTJ_MOUTH;
    if (s->mouth) {
        s->buffer.reset(new (std::nothrow) uint8_t[PTJSource::total]);
        if (!s->buffer) {
            delete s;
            return -1;
        }
    }
    s->stats.struct_bytes = sizeof(PTJStats);
    s->stats.session_id = cfg->session_id;
    s->stats.running = 1;
    *out = s;
    return 0;
}
int core_ptj_bind_capture_context(PTJSource *s, uint64_t session, uint64_t generation) {
    if (!s || !generation || !session || session != s->stats.session_id)
        return PTJ_INVALID;
    s->bound = true;
    return PTJ_ACCEPTED;
}
uint64_t core_ptj_image_subscription(const PTJSource *s) {
    return const_cast<PTJSource *>(s)->pollClient();
}
// The upstream IPC slot can be reused as soon as we return. Copy into the
// single owned buffer and never retain the producer pointer.
int core_ptj_submit_borrowed(PTJSource *s, const uint8_t *pixels, const PTJMeta *m, uint64_t copy,
                             uint64_t sub) {
    if (!s || !s->mouth || !m || !pixels || !m->sensor_ns || !copy ||
        m->session_id != s->stats.session_id)
        return PTJ_INVALID;
    if (s->fd < 0 || sub != s->serial)
        return PTJ_NO_SUBSCRIBER;
    if (s->pending) {
        ++s->stats.drop_busy;
        return PTJ_BUSY;
    }
    ++s->borrow.admissions;
    Header h{{'L', 'U', 'M', '1'},
             1,
             sizeof(Header),
             PTJ_PIXELS,
             m->reserved,
             m->session_id,
             m->source_seq,
             m->sensor_ns,
             copy};
    memcpy(s->buffer.get(), &h, sizeof(h));
    memcpy(s->buffer.get() + sizeof(h), pixels, PTJ_PIXELS);
    s->pending = PTJSource::total;
    s->started = ipc::mono_ns();
    ++s->borrow.completions;
    s->borrow.last_completed_seq = s->borrow.last_admitted_seq = m->source_seq;
    s->borrow.last_subscription = sub;
    s->deliver(s->started);
    return PTJ_ACCEPTED;
}
int core_ptj_get_borrow_stats(const PTJSource *s, CoreBorrowStats *out) {
    *out = s->borrow;
    return 0;
}
int core_ptj_get_stats(const PTJSource *s, PTJStats *out) {
    *out = s->stats;
    return 0;
}
void core_ptj_reset_capture_epoch(PTJSource *) {}
void core_ptj_begin_stop(PTJSource *s) {
    if (s) {
        s->stats.running = 0;
        s->disconnect();
    }
}
void core_ptj_stop(PTJSource *s) { core_ptj_begin_stop(s); }
void core_ptj_destroy(PTJSource *s) { delete s; }
int core_ptj_bind_camera_catalog(PTJSource *, uint16_t, uint16_t, uint16_t) { return 0; }
// This adapter has no remote camera or PC Studio clients. Keep the optional
// stock and eye result subscriptions disabled for the lifetime of the daemon.
uint64_t core_ptj_stock_subscription(const PTJSource *) { return 0; }
void core_ptj_allow_results(PTJSource *, bool) {}
int core_ptj_submit_stock(PTJSource *, const PTJStockRecord *, uint64_t) {
    return PTJ_NO_SUBSCRIBER;
}
int core_ptj_submit_eye(PTJSource *, const PTJEyeRecord *, uint64_t) { return PTJ_NO_SUBSCRIBER; }
const char *core_start_stage() { return "threads"; }
int core_start_errno() { return ENOMEM; }
}
