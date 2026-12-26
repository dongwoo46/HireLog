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
