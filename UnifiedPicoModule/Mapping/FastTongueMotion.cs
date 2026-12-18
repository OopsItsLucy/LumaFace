using UnifiedPicoModule.Configuration;
using UnifiedPicoModule.Protocol;

namespace UnifiedPicoModule.Mapping;

/// <summary>
/// Maps a two-measurement Fast pose onto an avatar. Only elevation and the
/// strength of the vertical gesture have history. No length or X value is stored.
/// A neutral, reversal or missing signal can end assistance on that same frame.
/// One instance belongs to one module, inside the SDK write lock.
/// </summary>
public sealed class FastTongueMotion
{
    private ulong session;
    private ulong sensor;
    private float elevation, verticalEvidence;

    public void Reset()
    {
        session = sensor = 0;
        elevation = verticalEvidence = 0;
    }

    // VRCFT can poll the same camera sample repeatedly. Advancing on the source
    // clock keeps the response the same at different host and headset rates.
    private float Retention(MfrPacket packet, int milliseconds)
    {
        ulong now = packet.MouthSensorNs;
        bool continuous = sensor != 0 && session == packet.SessionId &&
            now >= sensor && now - sensor < 100_000_000UL;
        float keep = continuous && milliseconds > 0
            ? MathF.Exp(-((now - sensor) * 1e-6f) / milliseconds) : 0f;
        session = packet.SessionId;
        sensor = now;
        return keep;
    }

    // Follow deliberate motion immediately. Let brief fluctuations fall away
    // smoothly when the current profile still sees an extended tongue in the
    // same direction. Capping the evidence limits recovery time after a peak.
    private float VerticalConfidence(float y, float profile, float keep)
    {
        float magnitude = Math.Min(.38f, Math.Abs(y));
        if (profile > .55f && y * verticalEvidence > 0f)
            magnitude += Math.Max(0f, Math.Abs(verticalEvidence) - magnitude) * keep;
        verticalEvidence = profile > .55f ? MathF.CopySign(magnitude, y) : 0f;
        return HeadsetMouth.Smooth(profile, .55f, .82f)
             * HeadsetMouth.Smooth(magnitude, .18f, .32f);
    }

    private float EaseUp(float y, float keep)
    {
        if (y <= 0f)
        {
            elevation = 0f;
            return y;
        }
        // Catch up near centre instead of carrying the previous high angle
        // all the way to a sudden stop at zero. Zero always means zero.
        elevation = Math.Min(4f * y, elevation * keep + y * (1f - keep));
        return elevation;
    }

    // Called after freshness, valid-mask and face-ownership checks. The caller
    // passes the currently selected length, including any stronger native input.
    public (float Length, float X, float Y) Map(MfrPacket packet, float length, ModuleConfig config)
    {
        float rawX = packet[MouthChannel.TongueRight] - packet[MouthChannel.TongueLeft];
        float rawY = packet[MouthChannel.TongueUp] - packet[MouthChannel.TongueDown];
        bool protect = config.CombineFastTongueOut && config.GuardFastTongueLip;
        float keep = Retention(packet, config.FastUpSmoothingMs);

        if (protect)
        {
            // A central upward gesture can lose the PICO tip and fall inside
            // the normal direction fade at the same time. Trust a high profile
            // estimate earlier only with a real vertical signal. Neither length
            // alone nor low-amplitude motion while speaking triggers the assist.
            float profile = packet[MouthChannel.TongueOut];
            length = Math.Max(length, profile * VerticalConfidence(rawY, profile, keep));
        }
        else verticalEvidence = 0f;

        var (x, y) = HeadsetMouth.BalanceAxes(rawX, rawY, length,
            config.FastUpStartPercent, config.FastUpFullPercent);
        float tilt = EaseUp(protect && length == 0 ? 0f : y, keep);
        // Phase in only the added sideways component with a rising diagonal.
        // Never delay an actual lateral reversal or reuse the previous X sign.
        if (y > 0 && tilt < y) x = rawX + (x - rawX) * (tilt / y);

        if (protect)
        {
            // Two-stage tongue rigs extend past the lips in the second half
            // of TongueOut. A strong bend before that point can intersect the
            // face. Map a deliberate bend a little further out (at most 0.22
            // beyond the selected measurement), then unwind as it retracts.
            float bend = HeadsetMouth.Smooth(Math.Abs(tilt), .08f, .47f);
            float reach = HeadsetMouth.Smooth(length, .42f, .64f);
            // Use the unboosted length for tilt. Basing tilt on its own length
            // correction would make a small extension change turn into a jerk.
            float clearance = HeadsetMouth.Smooth(length, .53f, .79f);
            length += Math.Min(.22f, .76f * (1f - length)) * reach * bend;
            tilt *= clearance;
            x = rawX + (x - rawX) * clearance;
        }
        return (length, x, tilt);
    }
}
