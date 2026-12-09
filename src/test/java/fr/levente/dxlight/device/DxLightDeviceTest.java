package fr.levente.dxlight.device;

import fr.levente.dxlight.color.Rgb;
import fr.levente.dxlight.protocol.DeviceInfo;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

class DxLightDeviceTest {

    /** Fausse lampe : répond aux demandes d'information comme le vrai firmware 1.8.2. */
    static final class FakeLamp implements HidTransport {
        final List<byte[]> written = new CopyOnWriteArrayList<>();
        final BlockingQueue<byte[]> toHost = new LinkedBlockingQueue<>();

        @Override
        public void write(byte[] report) {
            written.add(report);
            if (report.length > 4 && report[0] == 'R' && report[1] == 'B') {
                int id = report[3] & 0xFF;
                if ((report[4] & 0xFF) == 0x82) {
                    toHost.add(sampleInfo(id));
                } else {
                    toHost.add(new byte[] {'R', 'B', 7, (byte) id, report[4], 1, 0});
                }
            }
        }

        @Override
        public Optional<byte[]> read(int timeoutMillis) {
            try {
                return Optional.ofNullable(toHost.poll(timeoutMillis, TimeUnit.MILLISECONDS));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return Optional.empty();
            }
        }

        @Override
        public void close() {
            // rien à libérer
        }

        byte[] allBytesWritten() {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            written.forEach(out::writeBytes);
            return out.toByteArray();
        }
    }

    static byte[] sampleInfo(int id) {
        byte[] r = new byte[64];
        r[0] = 'R'; r[1] = 'B'; r[3] = (byte) id; r[4] = (byte) 0x82;
        r[5] = 0; r[6] = 6; r[7] = 9; r[8] = 27; r[11] = 92; r[21] = 1; r[22] = 8; r[23] = 2;
        return r;
    }

    @Test
    void readsDeviceInfoThroughTheTransport() {
        FakeLamp lamp = new FakeLamp();
        try (DxLightDevice device = new DxLightDevice(lamp)) {
            DeviceInfo info = device.readInfo();

            assertThat(info.modelId()).isEqualTo("000609");
            assertThat(info.lampsAmount()).isEqualTo(92);
            assertThat(info.firmwareVersion()).isEqualTo("1.8.2");
        }
    }

    @Test
    void longSyncFramesAreSplitInto64ByteReports() {
        FakeLamp lamp = new FakeLamp();
        try (DxLightDevice device = new DxLightDevice(lamp)) {
            List<fr.levente.dxlight.protocol.LedSegment> segments = new java.util.ArrayList<>();
            for (int i = 1; i <= 92; i++) {
                segments.add(fr.levente.dxlight.protocol.LedSegment.single(i, new Rgb(i, 0, 0)));
            }
            device.sendSyncFrame(segments);

            assertThat(lamp.written).hasSize(8);   // 467 octets → 8 rapports
            assertThat(lamp.written).allMatch(r -> r.length <= 64);
            assertThat(lamp.allBytesWritten()).hasSize(467).startsWith('S', 'C');
        }
    }

    @Test
    void staticColorBlacksOutLedsBeyondTheStrip() {
        FakeLamp lamp = new FakeLamp();
        try (DxLightDevice device = new DxLightDevice(lamp)) {
            device.setColor(new Rgb(1, 2, 3), 92);

            byte[] frame = lamp.written.getFirst();
            assertThat(java.util.Arrays.copyOfRange(frame, 5, 15))
                    .containsExactly(1, 1, 2, 3, 92, 93, 0, 0, 0, (byte) 254);
        }
    }

    @Test
    void syncStatusReportsAreForwardedToTheListener() throws Exception {
        FakeLamp lamp = new FakeLamp();
        AtomicBoolean received = new AtomicBoolean();
        try (DxLightDevice device = new DxLightDevice(lamp)) {
            device.onSyncStatusChanged(received::set);
            lamp.toHost.add(new byte[] {'R', 'B', 8, 0, (byte) 0xF1, 0, 1, 0});

            long deadline = System.currentTimeMillis() + 2000;
            while (!received.get() && System.currentTimeMillis() < deadline) {
                Thread.sleep(20);
            }
            assertThat(received).isTrue();
        }
    }
}
