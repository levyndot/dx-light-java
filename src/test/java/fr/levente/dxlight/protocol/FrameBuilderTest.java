package fr.levente.dxlight.protocol;

import fr.levente.dxlight.color.Rgb;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FrameBuilderTest {

    private final FrameBuilder builder = new FrameBuilder(new MessageIdGenerator());

    @Test
    void readInfoFrameHasHeaderLengthIdCommandAndChecksum() {
        byte[] frame = builder.command(Command.READ_DEVICE_INFO);

        // 'R'(0x52) + 'B'(0x42) + 6 + id 2 + 0x82 = 0x11E → 0x1E
        assertThat(frame).containsExactly(0x52, 0x42, 6, 2, 0x82, 0x1E);
    }

    @Test
    void commandParametersAreWrittenAfterTheCommandCode() {
        byte[] frame = builder.command(Command.SET_LED_EFFECT, 3, 7);

        assertThat(frame).hasSize(8);
        assertThat(frame[2]).isEqualTo((byte) 8);
        assertThat(frame[4]).isEqualTo((byte) 0x85);
        assertThat(frame[5]).isEqualTo((byte) 3);
        assertThat(frame[6]).isEqualTo((byte) 7);
        assertThat(frame[7] & 0xFF).isEqualTo(FrameBuilder.checksum(frame, 7));
    }

    @Test
    void sectionLedEncodesFiveBytesPerSegment() {
        byte[] frame = builder.sectionLed(List.of(
                new LedSegment(1, new Rgb(10, 20, 30), 92),
                new LedSegment(93, Rgb.BLACK, LedSegment.END_OF_STRIP)));

        assertThat(frame).hasSize(16);
        assertThat(frame[4] & 0xFF).isEqualTo(0x86);
        assertThat(frame).startsWith(0x52, 0x42, 16);
        assertThat(java.util.Arrays.copyOfRange(frame, 5, 15))
                .containsExactly(1, 10, 20, 30, 92, 93, 0, 0, 0, (byte) 254);
    }

    @Test
    void syncFrameUsesScHeaderWithSixteenBitLength() {
        List<LedSegment> segments = Collections.nCopies(92, LedSegment.single(1, Rgb.WHITE));

        byte[] frame = builder.syncScreen(segments);

        int expectedLength = 7 + 92 * 5;
        assertThat(frame).hasSize(expectedLength);
        assertThat(frame[0]).isEqualTo((byte) 'S');
        assertThat(frame[1]).isEqualTo((byte) 'C');
        assertThat(((frame[2] & 0xFF) << 8) | (frame[3] & 0xFF)).isEqualTo(expectedLength);
        assertThat(frame[5] & 0xFF).isEqualTo(0x80);
        assertThat(frame[expectedLength - 1] & 0xFF).isEqualTo(FrameBuilder.checksum(frame, expectedLength - 1));
    }

    @Test
    void rbFrameRefusesMoreThan255Bytes() {
        List<LedSegment> tooMany = Collections.nCopies(50, LedSegment.single(1, Rgb.WHITE));

        assertThatThrownBy(() -> builder.sectionLed(tooMany)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void messageIdsWrapAroundWithoutZero() {
        MessageIdGenerator ids = new MessageIdGenerator();
        int last = 0;
        for (int i = 0; i < 600; i++) {
            last = ids.next();
            assertThat(last).isBetween(1, 254);
        }
        assertThat(last).isPositive();
    }
}
