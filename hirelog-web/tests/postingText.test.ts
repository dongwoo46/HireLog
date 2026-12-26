import assert from 'node:assert/strict';
import { test } from 'node:test';
import { parsePostingText } from '../src/utils/postingText.ts';

test('대괄호 줄과 기호 소제목은 소제목, 같은 줄에 이어진 글은 문단', () => {
    assert.deepEqual(parsePostingText('[회사 소개]\n■ 근무 조건\n【전형】 서류 후 면접'), [
        { type: 'heading', text: '회사 소개' },
        { type: 'heading', text: '근무 조건' },
        { type: 'heading', text: '전형' },
        { type: 'paragraph', text: '서류 후 면접' },
    ]);
});

test('글머리 줄은 점을 떼고 한 목록으로 묶고, 하위 글머리는 들여쓴다', () => {
    assert.deepEqual(parsePostingText('• 설계\n- 운영\n◦ 자동화\n: 문제상황\n•공백 없는 글머리'), [
        {
            type: 'list',
            items: [
                { text: '설계', depth: 0 },
                { text: '운영', depth: 0 },
                { text: '자동화', depth: 1 },
                { text: '문제상황', depth: 1 },
                { text: '공백 없는 글머리', depth: 0 },
            ],
        },
    ]);
});

test('번호 줄은 번호 목록, ※ 줄은 안내, 이어진 일반 줄은 한 문단', () => {
    assert.deepEqual(parsePostingText('1. 서류\n2) 면접\n※ 일정은 바뀔 수 있음\n첫 줄\n둘째 줄'), [
        { type: 'ordered', items: ['서류', '면접'] },
        { type: 'note', text: '일정은 바뀔 수 있음' },
        { type: 'paragraph', text: '첫 줄\n둘째 줄' },
    ]);
});

test('빈 줄과 보이지 않는 문자만 있는 줄은 문단을 나눈다', () => {
    assert.deepEqual(parsePostingText('앞\n⠀\n\u200b\n뒤'), [
        { type: 'paragraph', text: '앞' },
        { type: 'paragraph', text: '뒤' },
    ]);
});

test('글머리가 아닌 빼기 기호와 별표 강조는 그대로 둔다', () => {
    assert.deepEqual(parsePostingText('-5% 성장\n**강조** 문장'), [
        { type: 'paragraph', text: '-5% 성장\n**강조** 문장' },
    ]);
});
