"use strict";
/**
 * effect-cleanup — 효과 훅(useEffect · useLayoutEffect · useFocusEffect) 안에서 타이머·리스너·구독을 걸고
 * 정리 함수를 반환하지 않으면 보고(RN8). useFocusEffect(useCallback(() => …)) 꼴도 봄.
 */
const EFFECT_HOOKS = new Set(["useEffect", "useLayoutEffect", "useFocusEffect"]);
const SETUP_CALLS = new Set(["setInterval", "setTimeout"]);
const SETUP_METHODS = new Set(["addEventListener", "addListener", "subscribe"]);
const FUNCTION_TYPES = new Set(["FunctionExpression", "ArrowFunctionExpression", "FunctionDeclaration"]);

const calleeName = (c) => (c.type === "Identifier" ? c.name : c.type === "MemberExpression" && c.property.type === "Identifier" ? c.property.name : null);

/** 노드 아래 전부(안쪽 함수 포함 — 타이머는 콜백 안에서도 걸림)에서 설정 호출을 찾음. */
function hasSetup(node) {
  if (!node || typeof node.type !== "string") return false;
  if (node.type === "CallExpression") {
    const c = node.callee;
    if (c.type === "Identifier" && SETUP_CALLS.has(c.name)) return true;
    if (c.type === "MemberExpression" && c.property.type === "Identifier" && SETUP_METHODS.has(c.property.name)) return true;
  }
  for (const key of Object.keys(node)) {
    if (key === "parent") continue;
    const v = node[key];
    for (const k of Array.isArray(v) ? v : [v]) if (k && typeof k.type === "string" && hasSetup(k)) return true;
  }
  return false;
}

// 정리 함수를 돌려주는 호출 — `return store.subscribe(fn)`(Redux 관용구 · #1574 리뷰).
// addEventListener 는 undefined, RN·EventEmitter 의 addListener 는 객체(.remove())를 돌려줘 정리가 아님 —
// addListener 는 React Navigation(`navigation.addListener`)만 해지 함수를 돌려줌(#1604 리뷰)
const RETURNS_UNSUBSCRIBE = new Set(["subscribe", "listen", "onSnapshot", "onAuthStateChanged"]);
const isNavigation = (o) => (o.type === "Identifier" && o.name === "navigation") || (o.type === "MemberExpression" && o.property.type === "Identifier" && o.property.name === "navigation");

// RxJS 꼴 subscribe — 해지 함수가 아니라 Subscription 객체(.unsubscribe())를 돌려줌. 타입 없이 가르는 표지 셋:
// 받는 쪽 이름 끝 `$` · `.pipe(…)` 결과 · 관찰자 객체 하나만 인자(`{ next }`). 표지 없는 subscribe 는 Redux·zustand 해지 함수로 봄.
// 객체 인자가 둘 이상이면 graphql-ws `client.subscribe(payload, sink)` — 해지 함수 반환이라 제외(#1633 리뷰)
const endsWithDollar = (o) => (o.type === "Identifier" && o.name.endsWith("$")) || (o.type === "MemberExpression" && o.property.type === "Identifier" && o.property.name.endsWith("$"));
function isRxSubscribe(v) {
  if (!v || v.type !== "CallExpression" || v.callee.type !== "MemberExpression" || calleeName(v.callee) !== "subscribe") return false;
  const o = v.callee.object;
  return endsWithDollar(o) || (o.type === "CallExpression" && calleeName(o.callee) === "pipe")
    || (v.arguments.length === 1 && v.arguments[0].type === "ObjectExpression");
}

/** RxJS subscribe 결과를 담은 변수 이름들 — `const sub = data$.subscribe(f); return sub;` 를 가르려고. 안쪽 함수는 제외(가려진 같은 이름 · #1633 리뷰). */
function rxBindings(fn) {
  const names = new Set();
  const walk = (node) => {
    if (!node || typeof node.type !== "string" || FUNCTION_TYPES.has(node.type)) return;
    if (node.type === "VariableDeclarator" && node.id.type === "Identifier" && isRxSubscribe(node.init)) names.add(node.id.name);
    for (const key of Object.keys(node)) {
      if (key === "parent") continue;
      const v = node[key];
      for (const k of Array.isArray(v) ? v : [v]) if (k && typeof k.type === "string") walk(k);
    }
  };
  walk(fn.body);
  return names;
}

/** 정리 함수로 보이는 값(함수 · 함수 값 식별자·멤버 · 해지 함수를 돌려주는 호출 · `.bind(…)`). `undefined` 는 정리가 아님(#1604 리뷰). */
function isCleanupValue(v, rx) {
  if (!v) return false;
  if (v.type === "Identifier" && (v.name === "undefined" || rx.has(v.name))) return false;
  if (FUNCTION_TYPES.has(v.type) || v.type === "Identifier" || v.type === "MemberExpression") return true;
  if (v.type !== "CallExpression") return false;
  const name = calleeName(v.callee) || "";
  if (name === "addListener") return v.callee.type === "MemberExpression" && isNavigation(v.callee.object);
  if (name === "bind") return v.callee.type === "MemberExpression";
  return RETURNS_UNSUBSCRIBE.has(name) && !isRxSubscribe(v);
}

/** 효과 함수가 정리 함수를 반환하나 — 중첩 블록(if·try)의 return 까지, 안쪽 함수의 return 은 제외. */
function returnsCleanup(fn) {
  const rx = rxBindings(fn);
  if (fn.body.type !== "BlockStatement") return isCleanupValue(fn.body, rx);
  const walk = (node) => {
    if (!node || typeof node.type !== "string" || FUNCTION_TYPES.has(node.type)) return false;
    if (node.type === "ReturnStatement") return isCleanupValue(node.argument, rx);
    for (const key of Object.keys(node)) {
      if (key === "parent") continue;
      const v = node[key];
      for (const k of Array.isArray(v) ? v : [v]) if (k && typeof k.type === "string" && walk(k)) return true;
    }
    return false;
  };
  return fn.body.body.some(walk);
}

module.exports = {
  meta: {
    type: "problem",
    docs: { description: "효과 훅의 타이머·리스너·구독에는 정리 함수 (RN8)" },
    schema: [],
    messages: { noCleanup: "효과 안에서 타이머·리스너·구독을 걸었는데 정리 함수를 반환하지 않습니다 (RN8)" },
  },
  create(context) {
    return {
      CallExpression(node) {
        if (!EFFECT_HOOKS.has(calleeName(node.callee) || "")) return;
        let fn = node.arguments[0];
        if (fn && fn.type === "CallExpression" && calleeName(fn.callee) === "useCallback") fn = fn.arguments[0];
        if (!fn || !FUNCTION_TYPES.has(fn.type)) return;
        if (hasSetup(fn.body) && !returnsCleanup(fn)) context.report({ node, messageId: "noCleanup" });
      },
    };
  },
};
