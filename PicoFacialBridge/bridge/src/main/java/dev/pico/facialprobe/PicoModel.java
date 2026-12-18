package dev.pico.facialprobe;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.channels.FileChannel;
import java.util.Collections;
import java.util.Map;

/** CPU-only inference in the Android app. No download and no DSP contention with stock tracking. */
final class PicoModel implements AutoCloseable {
    private static final String ASSET = "pico_mouth50_lite_v2.onnx";
    private final OrtSession.SessionOptions options;
    private final OrtSession session;
    private final OnnxTensor input, output;
    private final FloatBuffer image = buffer(MouthMath.IMAGE), values = buffer(50);
    private final Map<String, OnnxTensor> inputs, outputs;

    private static FloatBuffer buffer(int n) {
        return ByteBuffer.allocateDirect(n * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
    }

    /**
     * Map the uncompressed asset and allocate reusable input and output buffers once. Release
     * partially opened native objects if loading fails.
     */
    PicoModel(Context context) throws IOException, OrtException {
        OrtEnvironment env = OrtEnvironment.getEnvironment();
        options = new OrtSession.SessionOptions();
        OrtSession s = null;
        OnnxTensor in = null, out = null;
        try {
            options.setIntraOpNumThreads(2);
            options.setInterOpNumThreads(1);
            options.addConfigEntry("session.intra_op.allow_spinning", "0");
            options.addConfigEntry("session.inter_op.allow_spinning", "0");
            options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT);
            try (AssetFileDescriptor fd = context.getAssets().openFd(ASSET);
                    FileInputStream stream = fd.createInputStream()) {
                ByteBuffer model =
                        stream.getChannel()
                                .map(
                                        FileChannel.MapMode.READ_ONLY,
                                        fd.getStartOffset(),
                                        fd.getLength());
                s = env.createSession(model, options);
            }
            if (!s.getInputNames().contains("frame") || !s.getOutputNames().contains("blendshapes"))
                throw new IOException("Unerwartetes Mundmodell");
            in = OnnxTensor.createTensor(env, image, new long[] {1, 1, 400, 400});
            out = OnnxTensor.createTensor(env, values, new long[] {1, 50});
        } catch (IOException | RuntimeException | OrtException | LinkageError e) {
            if (in != null) in.close();
            if (out != null) out.close();
            if (s != null) s.close();
            options.close();
            throw e;
        }
        session = s;
        input = in;
        output = out;
        inputs = Collections.singletonMap("frame", input);
        outputs = Collections.singletonMap("blendshapes", output);
    }

    void predict(byte[] raw, float[] result) throws OrtException {
        // Model contract is unflipped GRAY8 in native 400x400, then /255.
        NativeBindings.normalizeMouth(raw, image);
        try (OrtSession.Result ignored = session.run(inputs, outputs)) {
            for (int i = 0; i < 9; ++i) result[i] = values.get(32 + i);
            result[MouthMath.ROLL] = values.get(43);
        }
    }

    @Override
    public void close() throws OrtException {
        input.close();
        output.close();
        try {
            session.close();
        } finally {
            options.close();
        }
    }
}
