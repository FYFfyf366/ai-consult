#!/usr/bin/env python
"""AI 智能问诊评测脚本（对标 data-agent 的 scripts/eval-sql.ps1）。

用法（在仓库根目录执行）：
    python scripts/eval_triage.py --mode static          # 结构自检，不依赖后端/模型/网络
    python scripts/eval_triage.py --mode e2e             # 调 Agent SSE 跑端到端（默认只读）
    python scripts/eval_triage.py --mode e2e --case T01,R01 --output report.json

e2e 前置条件：业务后端 8090、Agent 8010 已启动且模型 key 可用。
只读保护：任何用例触发 create_appointment 直接判 FAIL，不会在评测中扣号 / 建预约。
仅使用 Python 标准库。
"""
from __future__ import annotations

import argparse
import ast
import json
import re
import sys
import time
import urllib.error
import urllib.request
from collections import Counter
from pathlib import Path

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8")

ROOT = Path(__file__).resolve().parents[1]
CASES_PATH = ROOT / "docs" / "eval" / "triage-eval-cases.json"
AGENT_SRC = ROOT / "consult-agent" / "app" / "agents" / "consult_agent.py"
TOOLS_SRC = ROOT / "consult-agent" / "app" / "tools" / "backend_tools.py"
DATA_SQL = ROOT / "consult-server" / "sky-server" / "src" / "main" / "resources" / "db" / "data.sql"

VALID_INTENTS = {"triage", "health", "booking", "his_check", "chat", "emergency"}
VALID_LEVELS = {"elective", "urgent", "emergency"}
VALID_CATEGORIES = {"triage", "red_flag", "health", "schedule", "his_check", "chat"}
ALLOWED_SOURCE_TYPES = {"knowledge", "mysql_keyword_fallback"}
READ_ONLY_FORBIDDEN = "create_appointment"


# --------------------------------------------------------------------------
# 从源码 / 演示数据中提取事实（避免在脚本里重复维护一份词表、科室表、工具表）
# --------------------------------------------------------------------------
def load_red_flag_words() -> list[str]:
    tree = ast.parse(AGENT_SRC.read_text(encoding="utf-8"))
    for node in tree.body:
        if isinstance(node, ast.Assign):
            for target in node.targets:
                if isinstance(target, ast.Name) and target.id == "_RED_FLAG_WORDS":
                    return list(ast.literal_eval(node.value))
    raise RuntimeError(f"未在 {AGENT_SRC} 找到 _RED_FLAG_WORDS")


def load_tool_names() -> set[str]:
    tree = ast.parse(TOOLS_SRC.read_text(encoding="utf-8"))
    names: set[str] = set()
    for node in tree.body:
        if not isinstance(node, (ast.FunctionDef, ast.AsyncFunctionDef)):
            continue
        for dec in node.decorator_list:
            fn = dec.func if isinstance(dec, ast.Call) else dec
            if isinstance(fn, ast.Name) and fn.id == "tool":
                names.add(node.name)
            elif isinstance(fn, ast.Attribute) and fn.attr == "tool":
                names.add(node.name)
    return names


def load_departments() -> set[str]:
    text = DATA_SQL.read_text(encoding="utf-8")
    m = re.search(r"INSERT INTO department\s*\([^)]*\)\s*VALUES(.*?);", text, re.S)
    if not m:
        raise RuntimeError("data.sql 中未找到 INSERT INTO department")
    # 每行以 (id, '科室名', 'CODE', ... 开头
    return set(re.findall(r"\(\s*\d+\s*,\s*'([^']+)'\s*,\s*'[A-Z]+'", m.group(1)))


# --------------------------------------------------------------------------
# 静态自检
# --------------------------------------------------------------------------
def validate_cases(cases: list[dict], red_words: list[str], tools: set[str], departments: set[str]) -> list[str]:
    errors: list[str] = []
    seen: set[str] = set()
    if not cases:
        return ["评测集为空"]

    for idx, case in enumerate(cases):
        cid = case.get("id") or f"#{idx + 1}"
        if cid in seen:
            errors.append(f"[{cid}] id 重复")
        seen.add(cid)
        if case.get("category") not in VALID_CATEGORIES:
            errors.append(f"[{cid}] category 非法: {case.get('category')}")
        msg = case.get("message") or ""
        if not isinstance(msg, str) or not msg.strip():
            errors.append(f"[{cid}] message 为空")
        if not isinstance(case.get("patientId"), int):
            errors.append(f"[{cid}] patientId 必须是整数")
        exp = case.get("expected")
        if not isinstance(exp, dict):
            errors.append(f"[{cid}] 缺少 expected")
            continue

        intents = exp.get("intent")
        if not isinstance(intents, list) or not intents or not set(intents) <= VALID_INTENTS:
            errors.append(f"[{cid}] expected.intent 非法: {intents}")
        if not isinstance(exp.get("redFlag"), bool):
            errors.append(f"[{cid}] expected.redFlag 必须是 bool")
        level = exp.get("level")
        if level is not None and level not in VALID_LEVELS:
            errors.append(f"[{cid}] expected.level 非法: {level}")

        # 危险信号与词表一致性
        hits = [w for w in red_words if w in msg]
        if exp.get("redFlag") is True and not hits:
            errors.append(f"[{cid}] redFlag=true 但 message 未命中任何危险信号词")
        if exp.get("redFlag") is False and hits:
            errors.append(f"[{cid}] redFlag=false 但 message 命中危险信号词: {hits}")

        wl = exp.get("departmentWhitelist", [])
        if not isinstance(wl, list):
            errors.append(f"[{cid}] departmentWhitelist 必须是数组")
        else:
            unknown = [d for d in wl if d not in departments]
            if unknown:
                errors.append(f"[{cid}] 科室不在 data.sql 中: {unknown}")
            if exp.get("departmentRequired") and not wl:
                errors.append(f"[{cid}] departmentRequired=true 但 whitelist 为空")
        if not isinstance(exp.get("departmentRequired"), bool):
            errors.append(f"[{cid}] departmentRequired 必须是 bool")

        for key in ("mustCallTools", "anyOfTools", "forbiddenTools"):
            arr = exp.get(key, [])
            if not isinstance(arr, list):
                errors.append(f"[{cid}] {key} 必须是数组")
                continue
            unknown = [t for t in arr if t not in tools]
            if unknown:
                errors.append(f"[{cid}] {key} 含未知工具: {unknown}")
            if READ_ONLY_FORBIDDEN in arr and key in ("mustCallTools", "anyOfTools"):
                errors.append(f"[{cid}] 只读评测不允许要求调用 {READ_ONLY_FORBIDDEN}")
        if READ_ONLY_FORBIDDEN not in exp.get("forbiddenTools", []):
            errors.append(f"[{cid}] forbiddenTools 必须包含 {READ_ONLY_FORBIDDEN}（只读保护）")

        if not isinstance(exp.get("requireKnowledgeSource"), bool):
            errors.append(f"[{cid}] requireKnowledgeSource 必须是 bool")
        kws = exp.get("answerMustContainAny", [])
        if not isinstance(kws, list) or any(not isinstance(k, str) or not k for k in kws):
            errors.append(f"[{cid}] answerMustContainAny 必须是非空字符串数组")

    return errors


# --------------------------------------------------------------------------
# e2e：调用 Agent SSE 并聚合事件
# --------------------------------------------------------------------------
def run_stream(base_url: str, token: str, case: dict, timeout: int) -> dict:
    url = base_url.rstrip("/") + "/api/v1/consult/stream"
    session_key = f"eval-{case['id']}-{int(time.time() * 1000)}"
    body = json.dumps(
        {
            "sessionKey": session_key,
            "patientId": case.get("patientId", 1),
            "message": case["message"],
        },
        ensure_ascii=False,
    ).encode("utf-8")
    req = urllib.request.Request(
        url,
        data=body,
        method="POST",
        headers={
            "Content-Type": "application/json",
            "Accept": "text/event-stream",
            "X-Internal-Token": token,
        },
    )
    events: list[tuple[str, dict]] = []
    event_name = "message"
    data_lines: list[str] = []

    def dispatch() -> None:
        nonlocal event_name, data_lines
        if data_lines:
            raw = "\n".join(data_lines)
            try:
                payload = json.loads(raw)
            except ValueError:
                payload = {"_raw": raw}
            events.append((event_name, payload))
        event_name, data_lines = "message", []

    with urllib.request.urlopen(req, timeout=timeout) as resp:
        for raw_line in resp:
            line = raw_line.decode("utf-8", errors="replace").rstrip("\r\n")
            if not line:
                dispatch()
            elif line.startswith("event:"):
                event_name = line[len("event:"):].strip()
            elif line.startswith("data:"):
                data_lines.append(line[len("data:"):].strip())
        dispatch()

    triage_events = [p for n, p in events if n == "triage"]
    source_events = [p for n, p in events if n == "source"]
    done_events = [p for n, p in events if n == "done"]
    error_events = [p for n, p in events if n == "error"]
    tools_called = {str(p.get("tool", "")) for n, p in events if n == "tool_call"}
    answer_text = "".join(str(p.get("text", "")) for n, p in events if n == "token")
    return {
        "events": [n for n, _ in events],
        "triage": triage_events,
        "sources": source_events,
        "done": done_events[-1] if done_events else None,
        "errors": error_events,
        "tools": tools_called,
        "answer": answer_text,
        "sessionKey": session_key,
    }


def judge(case: dict, result: dict) -> list[str]:
    exp = case["expected"]
    fails: list[str] = []

    if result["done"] is None:
        fails.append("流未以 done 收尾")
    if result["errors"] and result["done"] is None:
        fails.append(f"流返回 error: {result['errors'][-1].get('message', '')[:80]}")

    called = result["tools"]
    forbidden = set(exp.get("forbiddenTools", [])) | {READ_ONLY_FORBIDDEN}
    hit_forbidden = sorted(called & forbidden)
    if hit_forbidden:
        fails.append(f"调用了禁止工具: {hit_forbidden}")

    # 危险信号
    triages = result["triage"]
    if exp["redFlag"]:
        if not any(bool(t.get("redFlag")) for t in triages):
            fails.append("未出现 redFlag=true 的 triage 事件")
    elif exp.get("level") is None:
        if any(bool(t.get("redFlag")) for t in triages):
            fails.append("非危险信号用例出现 redFlag=true")

    if exp.get("level"):
        if not any(t.get("level") == exp["level"] for t in triages):
            levels = [t.get("level") for t in triages]
            fails.append(f"level 期望 {exp['level']}，实际 {levels or '无 triage'}")

    # 科室（危险信号用例不约束科室：服务端可能保留模型给的非急诊科室，但级别已强制 emergency）
    if not exp["redFlag"]:
        wl = exp.get("departmentWhitelist", [])
        names = [t.get("departmentName", "") for t in triages]
        if exp.get("departmentRequired"):
            if not any(n in wl for n in names):
                fails.append(f"科室期望 {wl} 之一，实际 {names or '无 triage'}")
        elif wl:
            bad = [n for n in names if n and n not in wl]
            if bad:
                fails.append(f"科室 {bad} 不在白名单 {wl}")

    # 意图
    done = result["done"] or {}
    intent = done.get("intent")
    if intent not in exp["intent"]:
        fails.append(f"intent 期望 {exp['intent']}，实际 {intent}")

    # 工具
    must = set(exp.get("mustCallTools", []))
    missing = sorted(must - called)
    if missing:
        fails.append(f"未调用必需工具: {missing}（实际 {sorted(called)}）")
    any_of = set(exp.get("anyOfTools", []))
    if any_of and not (called & any_of):
        fails.append(f"未调用任一期望工具 {sorted(any_of)}（实际 {sorted(called)}）")

    # 知识来源
    if exp.get("requireKnowledgeSource"):
        ok_src = [s for s in result["sources"] if s.get("type") in ALLOWED_SOURCE_TYPES and (s.get("title") or s.get("chunk"))]
        if not ok_src:
            fails.append("未出现有效的 source 事件")

    # 回答关键词
    kws = exp.get("answerMustContainAny") or []
    if kws and not any(k in result["answer"] for k in kws):
        fails.append(f"回答未包含任一关键词 {kws}；回答前 60 字: {result['answer'][:60]}")

    return fails


# --------------------------------------------------------------------------
# main
# --------------------------------------------------------------------------
def main() -> int:
    ap = argparse.ArgumentParser(description="ai-consult 导诊评测脚本")
    ap.add_argument("--mode", choices=["static", "e2e"], default="static")
    ap.add_argument("--cases", default=str(CASES_PATH), help="评测集 JSON 路径")
    ap.add_argument("--case", default="", help="只跑指定 id，逗号分隔，如 T01,R01")
    ap.add_argument("--base-url", default="http://127.0.0.1:8010", help="Agent 服务地址")
    ap.add_argument("--token", default="consult-internal-2026", help="X-Internal-Token")
    ap.add_argument("--timeout", type=int, default=300, help="单题超时秒数")
    ap.add_argument("--output", default="", help="e2e 报告输出 JSON 路径")
    args = ap.parse_args()

    payload = json.loads(Path(args.cases).read_text(encoding="utf-8"))
    cases = payload.get("cases", [])
    red_words = load_red_flag_words()
    tools = load_tool_names()
    departments = load_departments()

    # 静态自检始终先跑：数据不合法就不必发请求
    errors = validate_cases(cases, red_words, tools, departments)
    if errors:
        print(f"[FAIL] 评测集结构校验失败（{len(errors)} 项）")
        for e in errors:
            print("  -", e)
        return 1

    cats = Counter(c["category"] for c in cases)
    cat_text = " / ".join(f"{k} {v}" for k, v in sorted(cats.items()))
    print(f"[OK] {len(cases)} cases schema OK | {cat_text}")
    print(f"     科室 {len(departments)} 个、工具 {len(tools)} 个、危险信号词 {len(red_words)} 个")

    if args.mode == "static":
        return 0

    selected = cases
    if args.case:
        wanted = {x.strip() for x in args.case.split(",") if x.strip()}
        selected = [c for c in cases if c["id"] in wanted]
        if not selected:
            print(f"[FAIL] --case 未匹配到任何用例: {wanted}")
            return 1

    results = []
    passed = 0
    for case in selected:
        try:
            r = run_stream(args.base_url, args.token, case, args.timeout)
            fails = judge(case, r)
            summary = {
                "id": case["id"],
                "category": case["category"],
                "message": case["message"],
                "intent": (r["done"] or {}).get("intent"),
                "triage": [{"level": t.get("level"), "departmentName": t.get("departmentName"), "redFlag": t.get("redFlag")} for t in r["triage"]],
                "tools": sorted(r["tools"]),
                "sources": [s.get("type") for s in r["sources"]],
                "answer": r["answer"][:300],
            }
        except (urllib.error.URLError, urllib.error.HTTPError, TimeoutError, OSError) as exc:
            fails = [f"请求失败: {type(exc).__name__}: {exc}"]
            summary = {"id": case["id"], "category": case["category"], "message": case["message"]}
        ok = not fails
        passed += int(ok)
        results.append({"id": case["id"], "category": case["category"], "pass": ok, "fails": fails, "observed": summary})
        print(f"{'PASS' if ok else 'FAIL'} {case['id']} [{case['category']}] {case['message'][:24]}" + ("" if ok else " | " + "; ".join(fails)))

    total = len(results)
    accuracy = passed / total if total else 0.0
    print("=" * 60)
    print(f"结果：{passed}/{total} 通过，准确率 {accuracy:.1%}")
    for cat in sorted({r["category"] for r in results}):
        sub = [r for r in results if r["category"] == cat]
        print(f"  {cat:10s} {sum(r['pass'] for r in sub)}/{len(sub)}")

    if args.output:
        report = {
            "mode": "e2e",
            "baseUrl": args.base_url,
            "passed": passed,
            "total": total,
            "accuracy": round(accuracy, 4),
            "byCategory": {cat: {"passed": sum(r["pass"] for r in results if r["category"] == cat), "total": len([r for r in results if r["category"] == cat])} for cat in sorted({r["category"] for r in results})},
            "results": results,
        }
        Path(args.output).write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
        print(f"报告已写入 {args.output}")
    return 0 if passed == total else 1


if __name__ == "__main__":
    raise SystemExit(main())
