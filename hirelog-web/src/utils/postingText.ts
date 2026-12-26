export type PostingBlock =
    | { type: 'heading'; text: string }
    | { type: 'paragraph'; text: string }
    | { type: 'note'; text: string }
    | { type: 'list'; items: { text: string; depth: 0 | 1 }[] }
    | { type: 'ordered'; items: string[] };

// 원티드 원문에 섞인 점자 공백·폭 없는 문자. 그대로 두면 빈 줄이 문단으로 잡힘
const INVISIBLE = /[\u2800\u200b-\u200d\ufeff]/g;
const BRACKET_HEADING = /^[[【『《<＜]\s*([^\]】』》>＞]+?)\s*[\]】』》>＞]\s*(.*)$/;
const SYMBOL_HEADING = /^[■▶◆▣◈#]+\s*(.+)$/;
const NOTE = /^※\s*(.+)$/;
const ORDERED = /^\d{1,2}[.)]\s+(.+)$/;
// «-5%» 나 «**강조**» 는 글머리가 아니라서 - 와 * 는 뒤 공백 필수
const BULLET = /^(?:[•·⁕]\s*|[-*]\s+)(.+)$/;
const SUB_BULLET = /^(?:[◦∘⤷○]\s*|[:⎸]\s+)(.+)$/;

function appendBullet(blocks: PostingBlock[], text: string, depth: 0 | 1) {
    const last = blocks.at(-1);
    if (last?.type === 'list') last.items.push({ text, depth });
    else blocks.push({ type: 'list', items: [{ text, depth }] });
}

function appendOrdered(blocks: PostingBlock[], text: string) {
    const last = blocks.at(-1);
    if (last?.type === 'ordered') last.items.push(text);
    else blocks.push({ type: 'ordered', items: [text] });
}

function appendLine(blocks: PostingBlock[], line: string, joinsParagraph: boolean) {
    const last = blocks.at(-1);
    if (joinsParagraph && last?.type === 'paragraph') last.text += `\n${line}`;
    else blocks.push({ type: 'paragraph', text: line });
}

/** 저장된 공고 글의 줄 모양을 화면의 제목·목록·문단으로 읽음. 글자는 바꾸지 않고 글머리 기호만 뗌 */
export function parsePostingText(text: string): PostingBlock[] {
    const blocks: PostingBlock[] = [];
    let joinsParagraph = false;

    for (const raw of text.split('\n')) {
        const line = raw.replace(INVISIBLE, '').trim();
        const wasParagraph = joinsParagraph;
        joinsParagraph = false;
        if (!line) continue;

        const bracket = line.match(BRACKET_HEADING);
        const symbol = line.match(SYMBOL_HEADING);
        const sub = line.match(SUB_BULLET);
        const bullet = line.match(BULLET);
        const ordered = line.match(ORDERED);
        const note = line.match(NOTE);

        if (bracket) {
            blocks.push({ type: 'heading', text: bracket[1] });
            if (bracket[2]) appendLine(blocks, bracket[2], false);
        } else if (symbol) blocks.push({ type: 'heading', text: symbol[1] });
        else if (sub) appendBullet(blocks, sub[1], 1);
        else if (bullet) appendBullet(blocks, bullet[1], 0);
        else if (ordered) appendOrdered(blocks, ordered[1]);
        else if (note) blocks.push({ type: 'note', text: note[1] });
        else {
            appendLine(blocks, line, wasParagraph);
            joinsParagraph = true;
        }
    }
    return blocks;
}
