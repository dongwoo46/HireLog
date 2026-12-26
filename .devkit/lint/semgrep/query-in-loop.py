async def names(session, ids):
    out = []
    for i in ids:
        # ruleid: query-in-loop
        row = await session.get(User, i)
        out.append(row.name)
    return out


async def names_bulk(session, ids):
    # ok: query-in-loop
    rows = await session.execute(select(User).where(User.id.in_(ids)))
    return [r.name for r in rows.scalars()]


def touch(session, ids):
    for i in ids:
        # ruleid: query-in-loop
        session.execute(update(User).where(User.id == i))


async def counts(db, ids):
    for i in ids:
        # ruleid: query-in-loop
        n = await db.scalar(select(func.count()).where(Order.user_id == i))


class Repo:
    def legacy(self, ids):
        for i in ids:
            # ruleid: query-in-loop
            self._session.query(User).filter(User.id == i).first()


async def fetch_pages(client, urls):
    for u in urls:
        # ok: query-in-loop
        await client.get(u)


async def drain(conn, jobs):
    while jobs:
        # ruleid: query-in-loop
        await conn.execute(next_job(jobs.pop()))


async def stream(db, cursor):
    async for row in cursor:
        # ruleid: query-in-loop
        await db.refresh(row)


def totals(result, frame, creds, ids):
    for row in result.scalars().all():
        # ok: query-in-loop
        frame.query("x > 1")
        # ok: query-in-loop
        creds.refresh(request)


async def warm(redis, keys):
    for k in keys:
        # ok: query-in-loop
        await redis.get(k)
