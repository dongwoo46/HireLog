# 시험 파일 — semgrep --test 가 표식 다음 줄을 대조(ruleid 표식 = 걸려야 함 · ok 표식 = 통과해야 함)
from sqlalchemy import update


def compare_attr(order):
    # ruleid: status-literal-comparison
    if order.status == "PAID":
        return True


def compare_not_equal(order):
    # ruleid: status-literal-comparison
    return order.status != "VOIDED"


def compare_reversed(order):
    # ruleid: status-literal-comparison
    return "PAID" == order.status


def compare_name(status):
    # ruleid: status-literal-comparison
    return status == "READY"


def assign_attr(payment):
    # ruleid: status-literal-comparison
    payment.status = "FAILED"


def filter_in(Order):
    # ruleid: status-literal-comparison
    return Order.status.in_(("PAID",))


def filter_in_list(Order):
    # ruleid: status-literal-comparison
    return Order.status.in_(["PAID", "READY"])


def filter_not_in(Order):
    # ruleid: status-literal-comparison
    return Order.status.not_in(("VOIDED",))


def insert_values(session, Order):
    # ruleid: status-literal-comparison
    return session.execute(update(Order).values(status="VOIDED"))


def filter_by_status(session, Order):
    # ruleid: status-literal-comparison
    return session.query(Order).filter_by(status="PAID")


def compare_enum(order, OrderStatus):
    # ok: status-literal-comparison
    if order.status == OrderStatus.PAID:
        return True


def assign_enum(payment, PaymentStatus):
    # ok: status-literal-comparison
    payment.status = PaymentStatus.FAILED


def filter_in_enum(Order, OrderStatus):
    # ok: status-literal-comparison
    return Order.status.in_((OrderStatus.PAID, OrderStatus.READY))


def http_status_number(resp):
    # ok: status-literal-comparison
    return resp.status == 200


def http_status_keyword(Response):
    # ok: status-literal-comparison
    return Response(status=200)


def other_attribute(order):
    # ok: status-literal-comparison
    return order.status_message == "ok"


def other_keyword(notice):
    # ok: status-literal-comparison
    return notice.update(status_message="ok")


def values_enum(session, Order, OrderStatus):
    # ok: status-literal-comparison
    return session.execute(update(Order).values(status=OrderStatus.VOIDED))


class OrderStatus:
    # ok: status-literal-comparison
    PAID = "PAID"
    VOIDED = "VOIDED"


# ok: status-literal-comparison
STATUS_PAID = "PAID"


POINT_STATUS_CONFIRMED = "confirmed"


def compare_module_constant(row):
    # ok: status-literal-comparison
    return row.status == POINT_STATUS_CONFIRMED


def values_module_constant(q):
    # ok: status-literal-comparison
    return q.values(status=POINT_STATUS_CONFIRMED)


def compare_name_reversed(status):
    # ruleid: status-literal-comparison
    return "READY" == status


def compare_name_reversed_not_equal(status):
    # ruleid: status-literal-comparison
    return "READY" != status


def assign_name():
    # ruleid: status-literal-comparison
    status = "FAILED"
    return status


def assign_name_constant():
    # ok: status-literal-comparison
    status = POINT_STATUS_CONFIRMED
    return status
