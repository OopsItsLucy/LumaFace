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
