"""Phase 4A local Qwen contract. No benchmark prompts or answers."""
TEXT = {"type": "string"}
NUM = {"type": "number"}
INT = {"type": "integer"}
BOOL = {"type": "boolean"}


def obj(fields, required):
    return {"type": "object", "properties": fields, "required": required,
            "additionalProperties": False}


def lines(quantity):
    fields = {"name": TEXT}
    if quantity:
        fields.update(qty=NUM, unit=TEXT)
    return {"type": "array", "minItems": 1,
            "items": obj(fields, ["name", "qty"] if quantity else ["name"])}


def branch(names, required, **optional):
    # llama.cpp emits required properties first. Keep related arguments together.
    return obj({"op": {"type": "string", "enum": names.split()}, **required, **optional},
               ["op", *required])


SCHEMA = {"anyOf": [
    branch("sale", {"customer": TEXT, "items": lines(True)}),
    branch("restock", {"items": lines(True)}, price=NUM, selling=BOOL),
    branch("repay", {"customer": TEXT, "amount": NUM},
           method={"type": "string", "enum": ["CASH", "UPI"]}),
    branch("correct quote packs", {"items": lines(True)}),
    branch("capacity", {"items": lines(True)}, count=NUM),
    branch("change", {"items": lines(True), "amount": NUM}),
    branch("lookup comparePrice replenish", {"items": lines(False)}),
    branch("multiply add subtract divide", {"a": NUM, "b": NUM}, currency=BOOL),
    branch("dues", {"customer": TEXT}, amount=NUM),
    branch("compareDues", {"customer": TEXT, "other": TEXT}),
    branch("report", {"daysAgo": INT}),
    branch("compareDays", {"daysAgo": INT, "otherDaysAgo": INT}),
    branch("clarify advice", {"answer": TEXT}),
    branch("list low debtors cancel control legacy", {}),
]}
CONTRACT = """
Use op as the first key. Choose clarify with answer if a required fact is missing.
sale: customer (empty string for anonymous), items. Each line is name, qty, unit.
Include every stated item, even for an already spoken sale. Never infer a missing quantity.
restock: items, price if stated, selling only if explicitly a selling price.
repay: customer, amount, method when specified. Preserve CASH or UPI. Omit unknown method.
Use correct for a change to pending bill quantities, cancel to discard it.
When asked a new question, use the current request and carry over only relevant context.
Keep advice and clarification concise. Do not repeat the previous answer.
"""


def request(messages):
    system, *rest = messages
    return dict(messages=[dict(system, content=system["content"] + CONTRACT), *rest],
                chat_template_kwargs={"enable_thinking": True},
                max_tokens=640,
                response_format={"type": "json_schema", "json_schema": {
                    "name": "shop_plan", "strict": True, "schema": SCHEMA}})
