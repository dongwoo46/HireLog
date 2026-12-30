# devkit:test-exempt semgrep 규칙의 시험 조각 자체 — 판정은 semgrep --test · tests/external-call-names.test.js
async def charge(session, client, order):
    await session.execute(select_order(order))
    # ruleid: external-io-in-transaction
    await client.post("/charge", json=order)
    await session.commit()


async def charge_after_commit(session, client, order):
    await session.execute(select_order(order))
    await session.commit()
    # ok: external-io-in-transaction
    await client.post("/charge", json=order)


def notify(session, push, user):
    session.execute(update_user(user))
    # ruleid: external-io-in-transaction
    push.send(user.id, "done")
    session.commit()


class Checkout:
    async def pay(self, session, order):
        await session.execute(select_order(order))
        # ruleid: external-io-in-transaction
        await self.client.post("/charge", json=order)
        await session.commit()

    async def pay_in_block(self, session, order):
        async with session.begin():
            await session.execute(select_order(order))
            # ruleid: external-io-in-transaction
            await self._http.post("/charge", json=order)

    async def pay_after_block(self, session, order):
        async with session.begin():
            await session.execute(select_order(order))
        # ok: external-io-in-transaction
        await self.client.post("/charge", json=order)


def local_only(session, cache, user):
    session.execute(update_user(user))
    # ok: external-io-in-transaction
    cache.invalidate(user.id)
    session.commit()


async def register_holding(session, logistics_client, order):
    await session.execute(order.query)
    # ruleid: external-io-in-transaction
    result = await logistics_client.register(order)
    await session.commit()
    return result


async def register_after_commit(session, logistics_client, order):
    await session.execute(order.query)
    await session.commit()
    # ok: external-io-in-transaction
    await logistics_client.register(order)


class Refund:
    def __init__(self, billing_client):
        self._billing_client = billing_client

    async def cancel(self, session, payment):
        await session.execute(payment.query)
        # ruleid: external-io-in-transaction
        await self._billing_client.cancel(payment)
        await session.commit()
