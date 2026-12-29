package com.kone.manual.aireport;

import org.apache.poi.openxml4j.exceptions.InvalidFormatException;
import org.apache.poi.wp.usermodel.HeaderFooterType;
import org.apache.poi.xwpf.usermodel.ParagraphAlignment;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.xmlbeans.XmlException;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTStyles;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STTblLayoutType;
import org.springframework.core.io.ClassPathResource;

import javax.imageio.ImageIO;
import javax.imageio.stream.ImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** 현재 보고서 본문과 화면 그래프를 편집 가능한 Word 문서로 변환합니다. */
final class ReportMarkdownWord {
    private static final int MAX_MARKDOWN_LENGTH = 2_000_000;
    private static final int MAX_IMAGE_BYTES = 1_500_000;
    private static final Pattern CHART = Pattern.compile("^\\[\\[chart:([a-z0-9-]{1,60})]]$");
    private static final Pattern SEPARATOR = Pattern.compile("^:?-{3,}:?$");
    private static final Pattern NUMERIC = Pattern.compile(".*(건수|비율|대비|수)$");
    private static final String REPORT_STYLES = """
            <w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
              <w:docDefaults><w:rPrDefault><w:rPr>
                <w:rFonts w:ascii="Malgun Gothic" w:hAnsi="Malgun Gothic" w:eastAsia="Malgun Gothic"/>
                <w:sz w:val="21"/><w:szCs w:val="21"/><w:color w:val="293741"/>
              </w:rPr></w:rPrDefault></w:docDefaults>
              <w:style w:type="paragraph" w:default="1" w:styleId="Normal">
                <w:name w:val="Normal"/><w:pPr><w:widowControl/>
                <w:spacing w:before="0" w:after="100" w:line="300" w:lineRule="auto"/></w:pPr>
              </w:style>
              <w:style w:type="paragraph" w:styleId="Title">
                <w:name w:val="Title"/><w:basedOn w:val="Normal"/><w:pPr><w:keepNext/>
                <w:spacing w:before="0" w:after="240" w:line="300" w:lineRule="auto"/></w:pPr>
                <w:rPr><w:b/><w:color w:val="23495F"/><w:sz w:val="36"/></w:rPr>
              </w:style>
              <w:style w:type="paragraph" w:styleId="Heading1">
                <w:name w:val="heading 1"/><w:basedOn w:val="Normal"/><w:next w:val="Normal"/>
                <w:pPr><w:keepNext/><w:keepLines/><w:spacing w:before="280" w:after="120"
                w:line="280" w:lineRule="auto"/><w:outlineLvl w:val="0"/></w:pPr>
                <w:rPr><w:b/><w:color w:val="23495F"/><w:sz w:val="28"/></w:rPr>
              </w:style>
              <w:style w:type="paragraph" w:styleId="Heading2">
                <w:name w:val="heading 2"/><w:basedOn w:val="Normal"/><w:next w:val="Normal"/>
                <w:pPr><w:keepNext/><w:keepLines/><w:spacing w:before="180" w:after="80"
                w:line="260" w:lineRule="auto"/><w:outlineLvl w:val="1"/></w:pPr>
                <w:rPr><w:b/><w:color w:val="315B73"/><w:sz w:val="23"/></w:rPr>
              </w:style>
            </w:styles>
            """;

    private ReportMarkdownWord() {}

    record Request(String markdown, Map<String, String> charts) {}

    static byte[] write(Request request) throws IOException {
        if (request == null || request.markdown() == null || request.markdown().isBlank()
                || request.markdown().length() > MAX_MARKDOWN_LENGTH
                || request.charts() == null || request.charts().size() > 4) {
            throw new IllegalArgumentException("출력할 보고서 내용을 확인하세요.");
        }
        try (var doc = new XWPFDocument(); var output = new ByteArrayOutputStream()) {
            try {
                doc.createStyles().setStyles(CTStyles.Factory.parse(REPORT_STYLES));
            } catch (XmlException exception) {
                throw new IOException("보고서 문단 스타일을 생성하지 못했습니다.", exception);
            }
            try (var logo = new ClassPathResource("report/k-one-logo.png").getInputStream()) {
                doc.createParagraph().createRun().addPicture(logo, XWPFDocument.PICTURE_TYPE_PNG,
                        "k-one-logo.png", 1_600_000, (int) Math.round(1_600_000.0 * 729 / 2156));
            } catch (InvalidFormatException exception) {
                throw new IOException("보고서 로고를 삽입하지 못했습니다.", exception);
            }
            String[] lines = request.markdown().replace("\r", "").split("\n", -1);
            for (int index = 0; index < lines.length; index++) {
                String line = lines[index];
                var marker = CHART.matcher(line);
                if (marker.matches()) {
                    insertChart(doc, marker.group(1), request.charts().get(marker.group(1)));
                } else if (line.startsWith("|")) {
                    List<List<String>> rows = new ArrayList<>();
                    do {
                        List<String> cells = cells(lines[index]);
                        if (cells.stream().anyMatch(cell -> !SEPARATOR.matcher(cell).matches())) rows.add(cells);
                        index++;
                    } while (index < lines.length && lines[index].startsWith("|"));
                    index--;
                    if (!rows.isEmpty()) table(doc, rows);
                } else if (line.startsWith("# ")) {
                    paragraph(doc, line.substring(2), "Title", null, false);
                } else if (line.startsWith("## ")) {
                    paragraph(doc, line.substring(3), "Heading1", null, false);
                } else if (line.startsWith("### ")) {
                    paragraph(doc, line.substring(4), "Heading2", null, line.startsWith("### 부록 "));
                } else if (line.startsWith("[[ai]] ")) {
                    paragraph(doc, line.substring(7), "Normal", "C52222", false);
                } else if (line.startsWith("- ")) {
                    paragraph(doc, "•  " + line.substring(2), "Normal", null, false);
                } else if (!line.isBlank()) {
                    paragraph(doc, line, "Normal", null, false);
                }
            }
            // 본문 작성이 끝난 뒤 구역 속성을 추가해 문서의 마지막에 유지합니다.
            configurePage(doc);
            doc.write(output);
            return output.toByteArray();
        }
    }

    private static void configurePage(XWPFDocument doc) {
        var body = doc.getDocument().getBody();
        var section = body.isSetSectPr() ? body.getSectPr() : body.addNewSectPr();
        var size = section.isSetPgSz() ? section.getPgSz() : section.addNewPgSz();
        size.setW(BigInteger.valueOf(11906));
        size.setH(BigInteger.valueOf(16838));
        var margins = section.isSetPgMar() ? section.getPgMar() : section.addNewPgMar();
        margins.setTop(BigInteger.valueOf(1134));
        margins.setBottom(BigInteger.valueOf(1134));
        margins.setLeft(BigInteger.valueOf(1134));
        margins.setRight(BigInteger.valueOf(1134));
        margins.setHeader(BigInteger.valueOf(567));
        margins.setFooter(BigInteger.valueOf(567));
        margins.setGutter(BigInteger.ZERO);
        var header = doc.createHeader(HeaderFooterType.DEFAULT);
        var headerRun = header.createParagraph().createRun();
        headerRun.setFontFamily("Malgun Gothic");
        headerRun.setFontFamily("Malgun Gothic", org.apache.poi.xwpf.usermodel.XWPFRun.FontCharRange.eastAsia);
        headerRun.setText("SI 1사업본부 서울시교육청");
        var footer = doc.createFooter(HeaderFooterType.DEFAULT);
        var footerParagraph = footer.createParagraph();
        footerParagraph.setAlignment(ParagraphAlignment.RIGHT);
        var page = footerParagraph.getCTP().addNewFldSimple();
        page.setInstr("PAGE");
        page.addNewR().addNewT().setStringValue("1");
    }

    private static List<String> cells(String line) {
        String[] fields = line.substring(1, line.endsWith("|") ? line.length() - 1 : line.length())
                .split("\\|", -1);
        List<String> result = new ArrayList<>();
        for (String field : fields) result.add(field.strip());
        if (result.size() > 50) throw new IllegalArgumentException("보고서 표의 열이 너무 많습니다.");
        return result;
    }

    private static void table(XWPFDocument doc, List<List<String>> rows) {
        int columnCount = rows.stream().mapToInt(List::size).max().orElse(0);
        if (columnCount == 0 || rows.size() > 100_000)
            throw new IllegalArgumentException("보고서 표의 크기를 확인하세요.");
        var table = doc.createTable(1, columnCount);
        table.setWidth(9638);
        table.setCellMargins(35, 90, 35, 90);
        table.setTopBorder(XWPFTable.XWPFBorderType.SINGLE, 5, 0, "D9DFDA");
        table.setBottomBorder(XWPFTable.XWPFBorderType.SINGLE, 5, 0, "D9DFDA");
        table.setLeftBorder(XWPFTable.XWPFBorderType.SINGLE, 5, 0, "D9DFDA");
        table.setRightBorder(XWPFTable.XWPFBorderType.SINGLE, 5, 0, "D9DFDA");
        table.setInsideHBorder(XWPFTable.XWPFBorderType.SINGLE, 4, 0, "E3E7E4");
        table.setInsideVBorder(XWPFTable.XWPFBorderType.SINGLE, 4, 0, "E3E7E4");
        var tableProperties = table.getCTTbl().getTblPr();
        var layout = tableProperties.isSetTblLayout() ? tableProperties.getTblLayout() : tableProperties.addNewTblLayout();
        layout.setType(STTblLayoutType.FIXED);
        double[] weights = new double[columnCount];
        double totalWeight = 0;
        for (int column = 0; column < columnCount; column++) {
            String heading = column < rows.getFirst().size() ? rows.getFirst().get(column) : "";
            weights[column] = heading.contains("기간") || heading.contains("일자")
                    ? 2.4 : NUMERIC.matcher(heading).matches() ? .8 : 1.4;
            totalWeight += weights[column];
        }
        var grid = table.getCTTbl().getTblGrid();
        if (grid == null) grid = table.getCTTbl().addNewTblGrid();
        grid.getGridColList().clear();
        for (double weight : weights) {
            grid.addNewGridCol().setW(BigInteger.valueOf((long) (9638 * weight / totalWeight)));
        }
        for (int index = 0; index < rows.size(); index++) {
            var row = index == 0 ? table.getRow(0) : table.createRow();
            row.setCantSplitRow(true);
            if (index == 0) row.setRepeatHeader(true);
            for (int column = 0; column < columnCount; column++) {
                XWPFTableCell cell = row.getCell(column);
                cell.setWidth(Integer.toString((int) (9638 * weights[column] / totalWeight)));
                cell.setVerticalAlignment(XWPFTableCell.XWPFVertAlign.CENTER);
                if (index == 0) cell.setColor("DCE9F1");
                else if (index % 2 == 0) cell.setColor("F4F7F9");
                XWPFParagraph paragraph = cell.getParagraphs().getFirst();
                paragraph.setSpacingBefore(0);
                paragraph.setSpacingAfter(0);
                paragraph.setSpacingBetween(1.0);
                String heading = column < rows.getFirst().size() ? rows.getFirst().get(column) : "";
                if (NUMERIC.matcher(heading).matches()) paragraph.setAlignment(ParagraphAlignment.RIGHT);
                String value = column < rows.get(index).size() ? rows.get(index).get(column) : "";
                inline(paragraph, value, index == 0, null);
            }
        }
    }

    private static void paragraph(XWPFDocument doc, String text, String style, String color, boolean pageBreak) {
        XWPFParagraph paragraph = doc.createParagraph();
        paragraph.setStyle(style);
        if (pageBreak) paragraph.setPageBreak(true);
        inline(paragraph, text, false, color);
    }

    /** 본문의 강조 표시를 Word에서 편집 가능한 별도 글자 구간으로 유지합니다. */
    private static void inline(XWPFParagraph paragraph, String text, boolean bold, String color) {
        var matcher = Pattern.compile("\\*\\*(.+?)\\*\\*").matcher(text);
        int position = 0;
        while (matcher.find()) {
            run(paragraph, text.substring(position, matcher.start()), bold, color);
            run(paragraph, matcher.group(1), true, color);
            position = matcher.end();
        }
        run(paragraph, text.substring(position), bold, color);
    }

    private static void run(XWPFParagraph paragraph, String text, boolean bold, String color) {
        if (text.isEmpty()) return;
        var run = paragraph.createRun();
        run.setFontFamily("Malgun Gothic");
        run.setFontFamily("Malgun Gothic", org.apache.poi.xwpf.usermodel.XWPFRun.FontCharRange.eastAsia);
        if (bold) run.setBold(true);
        if (color != null) run.setColor(color);
        run.setText(text);
    }

    /** 이미지 크기와 형식을 먼저 확인하고 본문 마커 위치에 삽입합니다. */
    private static void insertChart(XWPFDocument doc, String key, String encoded) throws IOException {
        if (encoded == null || encoded.length() > Math.ceil(MAX_IMAGE_BYTES * 4.0 / 3.0) + 4)
            throw new IllegalArgumentException("보고서 그래프를 확인하세요.");
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(encoded);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("보고서 그래프 형식이 올바르지 않습니다.", exception);
        }
        if (bytes.length > MAX_IMAGE_BYTES || bytes.length < 24
                || bytes[0] != (byte) 0x89 || bytes[1] != 'P' || bytes[2] != 'N' || bytes[3] != 'G'
                || bytes[4] != 13 || bytes[5] != 10 || bytes[6] != 26 || bytes[7] != 10)
            throw new IllegalArgumentException("보고서 그래프는 PNG 형식이어야 합니다.");
        int width;
        int height;
        try (ImageInputStream image = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReaders(image);
            if (!readers.hasNext()) throw new IllegalArgumentException("보고서 그래프를 읽지 못했습니다.");
            var reader = readers.next();
            try {
                reader.setInput(image, true, true);
                width = reader.getWidth(0);
                height = reader.getHeight(0);
            } finally {
                reader.dispose();
            }
        }
        if (width < 1 || height < 1 || width > 6000 || height > 6000 || (long) width * height > 24_000_000)
            throw new IllegalArgumentException("보고서 그래프 크기를 확인하세요.");
        double scale = Math.min(1.0, 4_100_000.0 / (5_700_000.0 * height / width));
        int imageWidth = (int) Math.round(5_700_000 * scale);
        int imageHeight = (int) Math.round((double) imageWidth * height / width);
        try (var input = new ByteArrayInputStream(bytes)) {
            doc.createParagraph().createRun().addPicture(input, XWPFDocument.PICTURE_TYPE_PNG,
                    key + ".png", imageWidth, imageHeight);
        } catch (InvalidFormatException exception) {
            throw new IOException("보고서 그래프를 삽입하지 못했습니다.", exception);
        }
    }
}
