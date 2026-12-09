package fr.levente.dxlight.sync;

import com.sun.jna.Memory;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DxgiGuidTest {

    @Test
    void guidIsEncodedLikeTheWindowsStructure() {
        Memory guid = DxgiScreenSampler.guid("6f15aaf2-d208-4e89-9ab4-489535d34f9c");

        // Data1, Data2, Data3 en petit-boutiste, Data4 tel quel
        assertThat(guid.getByteArray(0, 16)).containsExactly(
                0xf2, 0xaa, 0x15, 0x6f, 0x08, 0xd2, 0x89, 0x4e,
                0x9a, 0xb4, 0x48, 0x95, 0x35, 0xd3, 0x4f, 0x9c);
    }
}
