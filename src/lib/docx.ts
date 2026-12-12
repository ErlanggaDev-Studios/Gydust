import { imageFromDataUrl, toBlocks, type Block } from "./blocks";
import type { Doc } from "./types";
import { countWords, formatDate, slugify } from "./text";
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

function paragraph(text: string, options: ParagraphOptions = {}): string {
  const properties: string[] = [];
  if (options.pageBreak) properties.push("<w:pageBreakBefore/>");
  properties.push(
    `<w:spacing w:before="${options.spaceBefore ?? 0}" w:after="${options.spaceAfter ?? 120}" w:line="300" w:lineRule="auto"/>`,
  );
  if (options.indent) {
    properties.push(`<w:ind w:left="${options.indent}"/>`);
  }
  const runProperties = [
    options.bold ? "<w:b/>" : "",
    options.italic ? "<w:i/>" : "",
    `<w:sz w:val="${options.size ?? 22}"/>`,
    options.color ? `<w:color w:val="${options.color}"/>` : "",
  ].join("");
  const runs = text
    .split("\n")
    .map((line, index) =>
      `${index > 0 ? "<w:r><w:br/></w:r>" : ""}<w:r><w:rPr>${runProperties}</w:rPr><w:t xml:space="preserve">${xml(line)}</w:t></w:r>`,
    )
    .join("");
  return `<w:p><w:pPr>${properties.join("")}</w:pPr>${runs}</w:p>`;
}

function blockParagraph(block: Block): string {
  switch (block.kind) {
    case "h1":
      return paragraph(block.text, { size: 40, bold: true, spaceBefore: 320, spaceAfter: 160 });
    case "h2":
      return paragraph(block.text, { size: 32, bold: true, spaceBefore: 280, spaceAfter: 140 });
    case "h3":
      return paragraph(block.text, { size: 26, bold: true, spaceBefore: 240, spaceAfter: 120 });
    case "quote":
      return paragraph(block.text, { italic: true, indent: 720, color: "555555" });
    default:
      return paragraph(block.text);
  }
}

export interface DocxInput {
  doc: Doc;
  bookTitle: string;
  author: string;
  cover?: string;
}

/** Bangun DOCX dengan halaman sampul, judul, dan isi naskah. */
export async function buildDocx({ doc, bookTitle, author, cover }: DocxInput): Promise<Blob> {
  const image = cover ? imageFromDataUrl(cover) : null;
  const hasImage = image !== null && image.mime === "image/jpeg";
  const width = 6 * 914400;
  const height = hasImage ? Math.round((width * 4) / 3) : 0;

  const coverParts: string[] = [];
  if (hasImage) {
    coverParts.push(
      `<w:p><w:pPr><w:jc w:val="center"/><w:spacing w:after="0"/></w:pPr><w:r><w:drawing><wp:inline distT="0" distB="0" distL="0" distR="0"><wp:extent cx="${width}" cy="${height}"/><wp:docPr id="1" name="Sampul"/><a:graphic><a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/picture"><pic:pic><pic:nvPicPr><pic:cNvPr id="1" name="sampul.jpeg"/><pic:cNvPicPr/></pic:nvPicPr><pic:blipFill><a:blip r:embed="rId1"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill><pic:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="${width}" cy="${height}"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></pic:spPr></pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>`,
    );
    coverParts.push(`<w:p><w:r><w:br w:type="page"/></w:r></w:p>`);
  }

  const header = [
    paragraph(bookTitle.toUpperCase(), { size: 18, color: "6F6455", spaceAfter: 180 }),
    paragraph(doc.title.trim() || "Tanpa judul", { size: 56, bold: true, spaceAfter: 200 }),
  ];
  if (author) header.push(paragraph(author, { size: 24, color: "444444", spaceAfter: 80 }));
  header.push(
    paragraph(
      `${formatDate(doc.updatedAt)} · ${countWords(doc.body).toLocaleString("id-ID")} kata`,
      { size: 18, color: "777777", spaceAfter: 320 },
    ),
  );

  const body = toBlocks(doc).map(blockParagraph).join("");

  const document =
    `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>` +
    `<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" ` +
    `xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" ` +
    `xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing" ` +
    `xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" ` +
    `xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture">` +
    `<w:body>${coverParts.join("")}${header.join("")}${body}` +
    `<w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="1418" w:right="1418" w:bottom="1418" w:left="1418" w:header="709" w:footer="709" w:gutter="0"/></w:sectPr>` +
    `</w:body></w:document>`;

  const contentTypes =
    `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>` +
    `<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">` +
    `<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>` +
    `<Default Extension="xml" ContentType="application/xml"/>` +
    (hasImage ? `<Default Extension="jpeg" ContentType="image/jpeg"/>` : "") +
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
    (hasImage
      ? `<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="media/sampul.jpeg"/>`
      : "") +
    `</Relationships>`;

  const entries: ZipEntry[] = [
    { name: "[Content_Types].xml", data: contentTypes },
    { name: "_rels/.rels", data: relationships },
    { name: "word/document.xml", data: document },
    { name: "word/_rels/document.xml.rels", data: documentRelationships },
  ];
  if (hasImage && image) {
    entries.push({ name: "word/media/sampul.jpeg", data: image.bytes });
  }

  return new Blob([createZip(entries)], {
    type: "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
  });
}

export function docxFileName(doc: Doc): string {
  return `${slugify(doc.title.trim() || "tanpa-judul")}.docx`;
}
