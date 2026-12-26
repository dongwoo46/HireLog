def load(repo, item_id):
    try:
        return repo.get(item_id)
    except LookupError as e:
        # ruleid: exception-text-in-response
        raise HTTPException(status_code=404, detail=str(e))


def load_formatted(repo, item_id):
    try:
        return repo.get(item_id)
    except LookupError as e:
        # ruleid: exception-text-in-response
        raise HTTPException(status_code=404, detail=f"not found: {e}")


def load_chained(repo, item_id):
    try:
        return repo.get(item_id)
    except LookupError as e:
        # ruleid: exception-text-in-response
        raise HTTPException(status_code=404, detail=str(e)) from e


def load_with_finally(repo, item_id, lock):
    try:
        return repo.get(item_id)
    except LookupError as e:
        # ruleid: exception-text-in-response
        raise HTTPException(status_code=404, detail=f"{e}") from e
    finally:
        lock.release()


def load_with_else(repo, item_id):
    try:
        item = repo.get(item_id)
    except (LookupError, KeyError) as e:
        if item_id:
            # ruleid: exception-text-in-response
            raise HTTPException(status_code=400, detail=repr(e))
        raise
    else:
        return item


def login_positional(client, code):
    try:
        return client.exchange(code)
    except ClientError as e:
        # ruleid: exception-text-in-response
        raise HTTPException(status.HTTP_400_BAD_REQUEST, f"auth server error: {e}") from e


def fast_positional(service, user):
    try:
        return service.start(user)
    except ValueError as exc:
        # ruleid: exception-text-in-response
        raise fastapi.HTTPException(status.HTTP_400_BAD_REQUEST, str(exc)) from exc


def attribute_text(service):
    try:
        return service.run()
    except ServiceError as err:
        # ruleid: exception-text-in-response
        raise HTTPException(status_code=409, detail=f"conflict: {err.message}")


def conversion_flag(service):
    try:
        return service.run()
    except ServiceError as e:
        # ruleid: exception-text-in-response
        raise HTTPException(status_code=400, detail=f"bad: {e!r}")


def response_body(service):
    try:
        return service.run()
    except ServiceError as e:
        # ruleid: exception-text-in-response
        return JSONResponse({"error": str(e)}, status_code=400)


def response_content_kw(service):
    try:
        return service.run()
    except ServiceError as e:
        # ruleid: exception-text-in-response
        return responses.PlainTextResponse(content=e.args[0], status_code=400)


def load_safe(repo, item_id, logger):
    try:
        return repo.get(item_id)
    except LookupError as e:
        logger.exception("item_lookup_failed")
        # ok: exception-text-in-response
        raise HTTPException(status_code=404, detail="not found") from e


def log_original(client, order, log):
    try:
        return client.charge(order)
    except TimeoutError as e:
        # ok: exception-text-in-response
        log.warning("payment.timeout", detail=str(e))
        raise PaymentUnavailable() from e


def record_failure(db, job):
    try:
        job.run()
    except Exception as e:
        # ok: exception-text-in-response
        db.add(JobFailure(job_id=job.id, detail=repr(e)))
        raise


def not_found_positional():
    # ok: exception-text-in-response
    raise HTTPException(404, "missing")
