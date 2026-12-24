package com.tabletennis.app.common.util;

import org.junit.jupiter.api.Test;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CsvUtilsUnitTest {

    @Test
    void writesUtf8BomAndEscapesSpecialCharacters() {
        byte[] bytes = CsvUtils.toCsvBytesWithBom(
            List.of("클럽/동호회/단체", "지역"),
            List.of(
                List.of("마포,탁구클럽", "서울 \"마포구\""),
                List.of("강남동호회", "서울 강남구")
            )
        );

        assertThat(bytes[0]).isEqualTo((byte) 0xEF);
        assertThat(bytes[1]).isEqualTo((byte) 0xBB);
        assertThat(bytes[2]).isEqualTo((byte) 0xBF);

        String decoded = CsvUtils.decode(bytes);
        List<CsvUtils.CsvRow> rows = CsvUtils.parse(decoded);
        assertThat(rows).hasSize(3);
        assertThat(rows.get(0).cells()).containsExactly("클럽/동호회/단체", "지역");
        assertThat(rows.get(1).cells()).containsExactly("마포,탁구클럽", "서울 \"마포구\"");
        assertThat(rows.get(2).cells()).containsExactly("강남동호회", "서울 강남구");
    }

    @Test
    void decodesMs949FallbackForKoreanExcelCsv() {
        String raw = "클럽/동호회/단체,지역\r\n한글클럽,서울시\r\n";
        byte[] ms949Bytes = raw.getBytes(Charset.forName("MS949"));

        String decoded = CsvUtils.decode(ms949Bytes);
        List<CsvUtils.CsvRow> rows = CsvUtils.parse(decoded);

        assertThat(rows).hasSize(2);
        assertThat(rows.get(1).cells()).containsExactly("한글클럽", "서울시");
    }

    @Test
    void detectsExcelBinarySignatures() {
        assertThat(CsvUtils.isExcelBinary(new byte[]{0x50, 0x4B, 0x03, 0x04, 0x00})).isTrue();
        assertThat(CsvUtils.isExcelBinary(new byte[]{(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0})).isTrue();
        assertThat(CsvUtils.isExcelBinary("클럽/동호회/단체,지역".getBytes(StandardCharsets.UTF_8))).isFalse();
    }
}
