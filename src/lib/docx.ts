/** Ekspor DOCX: dokumen Word dengan sampul, judul, bab, dan gaya sebaris. */

import { parseBlocks } from "./blocks";
import type { Block, Run } from "./blocks";
import type { ExportDocument } from "./canvas";
import { jpegFromDataUrl } from "./covers";
import { richToMarkdown } from "./richtext";
import { createZip, type ZipEntry } from "./zip";

function xml(value: string): string {
  return value
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;");
}

interface ParagraphOptions {
  size?: number;
  bold?: boolean;
  italic?: boolean;
  color?: string;
  spaceBefore?: number;
  spaceAfter?: number;
  indent?: number;
  pageBreak?: boolean;
}

function runXml(text: string, run: Run, size: number, color?: string): string {
  if (!text) return "";
  const props = [
    run.bold ? "<w:b/>" : "",
    run.italic ? "<w:i/>" : "",
    run.code ? '<w:rFonts w:ascii="Consolas" w:hAnsi="Consolas"/>' : "",
    `<w:sz w:val="${size}"/>`,
    color ? `<w:color w:val="${color}"/>` : "",
  ].join("");
  return `<w:r><w:rPr>${props}</w:rPr><w:t xml:space="preserve">${xml(text)}</w:t></w:r>`;
}

function paragraph(runs: Run[], options: ParagraphOptions = {}): string {
  const properties: string[] = [];
  if (options.pageBreak) properties.push("<w:pageBreakBefore/>");
  properties.push(
    `<w:spacing w:before="${options.spaceBefore ?? 0}" w:after="${options.spaceAfter ?? 120}" w:line="300" w:lineRule="auto"/>`,
  );
  if (options.indent) properties.push(`<w:ind w:left="${options.indent}"/>`);
  const size = options.size ?? 22;
  const text = runs
    .map((item) =>
      runXml(item.text, { ...item, bold: item.bold || Boolean(options.bold), italic: item.italic || Boolean(options.italic) }, size, options.color),
    )
    .join("");
  return `<w:p><w:pPr>${properties.join("")}</w:pPr>${text}</w:p>`;
}

function blockParagraph(block: Block): string {
  switch (block.kind) {
    case "h1":
      return paragraph(block.runs, { size: 40, bold: true, spaceBefore: 320, spaceAfter: 160 });
    case "h2":
      return paragraph(block.runs, { size: 32, bold: true, spaceBefore: 280, spaceAfter: 140 });
    case "h3":
      return paragraph(block.runs, { size: 26, bold: true, spaceBefore: 240, spaceAfter: 120 });
    case "quote":
      return paragraph(block.runs, { italic: true, indent: 720, color: "555555" });
    case "bullet":
      return paragraph([{ text: "•  ", bold: false, italic: false, code: false }, ...block.runs], { indent: 360, spaceAfter: 80 });
    case "rule":
      return paragraph([{ text: "— — —", bold: false, italic: false, code: false }], { color: "999999", spaceBefore: 120, spaceAfter: 120 });
    default:
      return paragraph(block.runs);
  }
}

export async function buildDocx(doc: ExportDocument): Promise<Blob> {
  const image = doc.cover?.image ? await jpegFromDataUrl(doc.cover.image) : null;
  const width = 6 * 914400;
  const height = image ? Math.round((width * image.height) / image.width) : 0;
  const coverParts: string[] = [];
  if (image) {
    coverParts.push(
      `<w:p><w:pPr><w:jc w:val="center"/><w:spacing w:after="0"/></w:pPr><w:r><w:drawing><wp:inline distT="0" distB="0" distL="0" distR="0"><wp:extent cx="${width}" cy="${height}"/><wp:docPr id="1" name="Sampul"/><a:graphic><a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/picture"><pic:pic><pic:nvPicPr><pic:cNvPr id="1" name="sampul.jpeg"/><pic:cNvPicPr/></pic:nvPicPr><pic:blipFill><a:blip r:embed="rId1"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill><pic:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="${width}" cy="${height}"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></pic:spPr></pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>`,
    );
    coverParts.push(`<w:p><w:r><w:br w:type="page"/></w:r></w:p>`);
  }

  const header: string[] = [];
  if (!doc.cover) {
    header.push(
      paragraph([{ text: doc.title.trim() || "Tanpa judul", bold: false, italic: false, code: false }], {
        size: 56,
        bold: true,
        spaceAfter: 200,
      }),
    );
    if (doc.author.trim()) {
      header.push(
        paragraph([{ text: doc.author.trim(), bold: false, italic: false, code: false }], {
          size: 24,
          color: "444444",
          spaceAfter: 80,
        }),
      );
    }
  }

  const body: string[] = [];
  doc.sections.forEach((section, index) => {
    const repeated = doc.sections.length === 1 && section.title === doc.title;
    if (!repeated && section.title.trim()) {
      body.push(
        paragraph([{ text: section.title.trim(), bold: false, italic: false, code: false }], {
          size: 40,
          bold: true,
          spaceBefore: index === 0 ? 0 : 480,
          spaceAfter: 200,
          pageBreak: index > 0,
        }),
      );
    } else if (index > 0) {
      body.push(`<w:p><w:r><w:br w:type="page"/></w:r></w:p>`);
    }
    const markdown = richToMarkdown(section.body, section.spans);
    for (const block of parseBlocks(markdown)) body.push(blockParagraph(block));
  });

  const document =
    `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>` +
    `<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" ` +
    `xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" ` +
    `xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing" ` +
    `xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" ` +
    `xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture">` +
    `<w:body>${coverParts.join("")}${header.join("")}${body.join("")}` +
    `<w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="1418" w:right="1418" w:bottom="1418" w:left="1418" w:header="709" w:footer="709" w:gutter="0"/></w:sectPr>` +
    `</w:body></w:document>`;

  const contentTypes =
    `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>` +
    `<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">` +
    `<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>` +
    `<Default Extension="xml" ContentType="application/xml"/>` +
    (image ? `<Default Extension="jpeg" ContentType="image/jpeg"/>` : "") +
    `<Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>` +
    `</Types>`;

  const relationships =
    `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>` +
    `<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">` +
    `<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>` +
    `</Relationships>`;

  const documentRelationships =
    `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>` +
    `<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">` +
    (image
      ? `<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="media/sampul.jpeg"/>`
      : "") +
    `</Relationships>`;

  const entries: ZipEntry[] = [
    { name: "[Content_Types].xml", data: contentTypes },
    { name: "_rels/.rels", data: relationships },
    { name: "word/document.xml", data: document },
    { name: "word/_rels/document.xml.rels", data: documentRelationships },
  ];
  if (image) entries.push({ name: "word/media/sampul.jpeg", data: image.bytes });

  return new Blob([createZip(entries)], {
    type: "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
  });
}
