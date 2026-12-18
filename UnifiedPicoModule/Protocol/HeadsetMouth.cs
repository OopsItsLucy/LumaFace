using System.Buffers.Binary;
using UnifiedPicoModule.Core;
using UnifiedPicoModule.Runtime;

namespace UnifiedPicoModule.Protocol;

// LFM1 is a narrow extra result on the already selected BridgeSplit peer.
// It cannot establish or keep a connection alive or drop native face demand.
// Fields follow pico-mouth50-v1 [32..40,43]. No image transport.
public sealed record HeadsetMouth(ulong Sensor, double ClockOffset, double Deadline, TongueView? View)
{
    public const int Size = 72;
    public const int MaxAgeMs = 200;
    public static bool Tagged(ReadOnlySpan<byte> b) => b.Length >= 4 && b[..4].SequenceEqual("LFM1"u8);

    // The caller has already checked the route. Validate the session and every
    // value before changing the current snapshot. An empty mask releases the overlay.
    public static bool TryRead(ReadOnlySpan<byte> b, ulong epoch, int mask, double now,
        HeadsetMouth? previous, out HeadsetMouth? result)
    {
        result = null;
        if (b.Length != Size || !Tagged(b) || epoch == 0 || mask is not (2 or 3) ||
            BinaryPrimitives.ReadInt32LittleEndian(b[4..]) != mask ||
            BinaryPrimitives.ReadUInt64LittleEndian(b[8..]) != epoch) return false;
        ulong sensor = BinaryPrimitives.ReadUInt64LittleEndian(b[16..]);
        float age = BinaryPrimitives.ReadSingleLittleEndian(b[24..]);
        int valid = BinaryPrimitives.ReadInt32LittleEndian(b[28..]);
        if (sensor is 0 or > long.MaxValue || (previous is not null && sensor <= previous.Sensor) ||
            !float.IsFinite(age) || age < 0 || age > MaxAgeMs || (valid & ~1023) != 0) return false;
        ulong bits = 0;
        var values = new float[MfrPacket.ChannelCount];
        for (int i = 0; i < 10; ++i)
        {
            float value = BinaryPrimitives.ReadSingleLittleEndian(b[(32 + i * 4)..]);
            if (!float.IsFinite(value) || value is < 0 or > 1) return false;
            if ((valid & (1 << i)) == 0)
            {
                if (value != 0) return false;
                continue;
            }
            int index = i == 9 ? 43 : 32 + i;
            bits |= 1UL << index;
            values[index] = value;
        }
        // An old sensor clock cannot regain freshness through packet delay.
        double when = sensor * 1e-9, estimate = now - age * 0.001 - when;
        double offset = Math.Min(estimate, previous?.ClockOffset ?? double.PositiveInfinity);
        double deadline = offset + when + MaxAgeMs * 0.001;
        if (bits == 0 || deadline <= now)
        {
            result = new(sensor, offset, now, null);
            return true;
        }
        var packet = new MfrPacket(epoch, sensor, sensor, 0, bits, age, MouthState.Fresh, values);
        result = new(sensor, offset, deadline,
            new TongueView(true, 0, 0, 0, "LumaFace", epoch, sensor, (deadline - now) * 1000,
                Mouth: packet, MouthMode: true));
        return true;
    }

    public static bool IsFastWithLength(TongueView? view)
    {
        if (view is not { Override: true, MouthMode: true, Status: "LumaFace",
                Mouth: { State: MouthState.Fresh } packet }) return false;
        const ulong fast = 127UL << (int)MouthChannel.TongueOut;
        const ulong roll = 1UL << (int)MouthChannel.TongueRoll;
        return packet.ValidMask == fast || packet.ValidMask == (fast | roll);
    }

    internal static float Smooth(float value, float start, float end)
    {
        float t = Math.Clamp((value - start) / (end - start), 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    /// <summary>
    /// Fit a symmetric two-axis response to the Fast profile, using only live headset
    /// weights. A clear lateral motion, extension and a signed vertical observation are
    /// all required. A zero axis stays zero. No memory of a previous direction is kept.
    ///
    /// Small vertical signals were over-amplified in 0.6.4, particularly when closing
    /// the jaw. A fixed, configurable range makes the same diagonal behave consistently
    /// while the jaw moves. Below the threshold the original signal passes unchanged.
    /// </summary>
    public static (float X, float Y) BalanceAxes(float x, float y, float length,
        int upStartPercent = 8, int upFullPercent = 28)
    {
        if (!float.IsFinite(x) || !float.IsFinite(y)) return (0f, 0f);
        if (!float.IsFinite(length)) return (x, y);
        if (upStartPercent is < 0 or > 95 || upFullPercent is < 5 or > 100 ||
            upFullPercent - upStartPercent < 5) return (x, y);
        float ax = Math.Abs(x), ay = Math.Abs(y);
        float lateral = Smooth(ax, .22f, .43f);
        float extended = Smooth(length, .29f, .56f);
        if (lateral == 0f || extended == 0f || ay == 0f) return (x, y);
        float vertical = y > 0
            ? Smooth(ay, upStartPercent / 100f, upFullPercent / 100f)
            : Smooth(ay, .075f, .225f);
        float mix = lateral * extended * vertical;
        if (mix == 0f) return (x, y);
        // Keep the dominant axis and raise the weaker one progressively toward a
        // diagonal. Do not normalize to a unit circle: the avatar uses separate axes.
        float target = Math.Clamp(.94f * Math.Max(ax, ay), .80f, .94f);
        ax += Math.Max(0, target - ax) * mix;
        ay += Math.Max(0, target - ay) * mix;
        return (MathF.CopySign(ax, x), MathF.CopySign(ay, y));
    }

    /// <summary>
    /// PICO recognises a straight tongue well but can lose the tip when it points sideways.
    /// Both measurements come from the headset. Use the stronger one only during a clear
    /// direction or roll. A small direction while talking must not push the tongue out.
    /// Stateless by design: closing the mouth or losing either stream releases the assist.
    /// </summary>
    public static float? FastExtension(TongueView? view, float native)
    {
        if (!IsFastWithLength(view) || !float.IsFinite(native)) return null;
        var packet = view!.Mouth!;
        float x = Math.Abs(packet[MouthChannel.TongueLeft] - packet[MouthChannel.TongueRight]);
        float y = Math.Abs(packet[MouthChannel.TongueUp] - packet[MouthChannel.TongueDown]);
        float signal = Math.Max(Math.Max(x, y), packet.Has(MouthChannel.TongueRoll) ?
            packet[MouthChannel.TongueRoll] : 0f);
        // Fade in the measured profile extension between weak and deliberate movements.
        // Never exceed either measurement's maximum or carry a previous pose forward.
        float t = Math.Clamp((signal - .18f) / .32f, 0f, 1f);
        float profile = packet[MouthChannel.TongueOut] * (t * t * (3f - 2f * t));
        return Math.Clamp(Math.Max(native, profile), 0f, 1f);
    }

    // Even a fresh extension needs a fresh native face. This prevents a floating
    // tongue or a frozen cheek after tracking loss.
    public static TongueView? Live(SourceSnapshot? source, double now)
    {
        if (source is not { Source: SourceKind.Bridge, Protocol: InputProtocol.BridgeSplit,
            State: ConnectionState.Connected, DeviceMouth: { } latest } || now >= latest.Deadline) return null;
        var native = source.GroupedExpressions ? source.Mouth : source.Face;
        return native is { FaceValid: true } && MonotonicClock.Fresh(native.Arrival, now, MaxAgeMs)
            ? latest.View : null;
    }
}
