import { parsePostingText, type PostingBlock } from '../utils/postingText';

function BlockView({ block }: { block: PostingBlock }) {
    switch (block.type) {
        case 'heading':
            return <h4 className="pt-3 text-[15px] font-bold text-gray-900 first:pt-0">{block.text}</h4>;
        case 'note':
            return <p className="rounded-lg bg-gray-50 px-4 py-2.5 text-[13px] leading-6 text-gray-500">{block.text}</p>;
        case 'list':
            return (
                <ul className="space-y-1.5">
                    {block.items.map((item, index) => (
                        <li key={index} className={`flex gap-2.5 ${item.depth ? 'ml-5' : ''}`}>
                            <span
                                aria-hidden
                                className={`mt-[11px] h-1 w-1 shrink-0 rounded-full ${item.depth ? 'bg-gray-300' : 'bg-[#3FB6B2]'}`}
                            />
                            <span>{item.text}</span>
                        </li>
                    ))}
                </ul>
            );
        case 'ordered':
            return (
                <ol className="list-decimal space-y-1.5 pl-5 marker:font-semibold marker:text-[#3FB6B2]">
                    {block.items.map((item, index) => <li key={index}>{item}</li>)}
                </ol>
            );
        case 'paragraph':
            return <p className="whitespace-pre-line">{block.text}</p>;
    }
}

/** title 과 같은 첫 소제목은 구역 제목과 겹쳐 생략 */
export function PostingText({ text, title }: { text: string; title?: string }) {
    const parsed = parsePostingText(text);
    const [first] = parsed;
    const blocks = first?.type === 'heading' && first.text === title ? parsed.slice(1) : parsed;

    return (
        <div className="space-y-3 break-words break-keep text-[15px] leading-7 text-gray-700">
            {blocks.map((block, index) => <BlockView key={index} block={block} />)}
        </div>
    );
}
