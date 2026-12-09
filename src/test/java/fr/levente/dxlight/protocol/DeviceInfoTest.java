package fr.levente.dxlight.protocol;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DeviceInfoTest {

    /** Réponse reconstituée à partir des valeurs vues dans le journal de DX Light. */
    static byte[] sampleResponse(int id) {
        byte[] r = new byte[64];
        r[0] = 'R';
        r[1] = 'B';
        r[2] = 25;
        r[3] = (byte) id;
        r[4] = (byte) 0x82;
        r[5] = 0x00; r[6] = 0x06; r[7] = 0x09;          // modèle 000609
        r[8] = 27;                                      // écran 27"
        r[11] = 92;                                     // 92 LED
        byte[] uuid = {(byte) 0xcd, (byte) 0xab, 0x2e, (byte) 0xd7, (byte) 0xbe, (byte) 0xbc, (byte) 0xb9, 0x3f};
        System.arraycopy(uuid, 0, r, 12, 8);
        r[21] = 1; r[22] = 8; r[23] = 2;                // firmware 1.8.2
        return r;
    }

    @Test
    void parsesTheFieldsOfTheInfoResponse() {
        DeviceInfo info = DeviceInfo.parse(sampleResponse(5));

        assertThat(info.modelId()).isEqualTo("000609");
        assertThat(info.uuid()).isEqualTo("cdab2ed7bebcb93f");
        assertThat(info.firmwareVersion()).isEqualTo("1.8.2");
        assertThat(info.lampsAmount()).isEqualTo(92);
        assertThat(info.displaySize()).isEqualTo(27);
        assertThat(info.supportsScFrames()).isTrue();
    }

    @Test
    void oldFirmwareDoesNotSupportScFrames() {
        DeviceInfo info = new DeviceInfo("000609", "x", "1.0.2", 92, 27);

        assertThat(info.supportsScFrames()).isFalse();
    }

    @Test
    void rejectsResponsesWithoutRbHeader() {
        byte[] invalid = sampleResponse(1);
        invalid[0] = 'X';

        assertThatThrownBy(() -> DeviceInfo.parse(invalid)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void comparesVersionsNumerically() {
        assertThat(DeviceInfo.compareVersion("1.10.0", "1.9.9")).isPositive();
        assertThat(DeviceInfo.compareVersion("1.8", "1.8.0")).isZero();
    }
}
