def fail_hard():
    # ruleid: forbidden-status-code
    raise HTTPException(status_code=500, detail="boom")


def fail_validation(body):
    # ruleid: forbidden-status-code
    return JSONResponse(body, status_code=422)


def fail_named():
    # ruleid: forbidden-status-code
    raise HTTPException(status_code=status.HTTP_500_INTERNAL_SERVER_ERROR, detail="boom")


def fail_qualified():
    # ruleid: forbidden-status-code
    raise fastapi.HTTPException(status_code=fastapi.status.HTTP_502_BAD_GATEWAY, detail="upstream")


def fail_positional():
    # ruleid: forbidden-status-code
    raise HTTPException(504, "timeout")


def fail_http_status():
    # ruleid: forbidden-status-code
    return JSONResponse({"ok": False}, status_code=HTTPStatus.UNPROCESSABLE_ENTITY)


def fail_http_status_call():
    # ruleid: forbidden-status-code
    return Response(status_code=HTTPStatus(423))


def response_positional():
    # ruleid: forbidden-status-code
    return JSONResponse({}, 502)


def plain_response_positional():
    # ruleid: forbidden-status-code
    return Response("x", 504)


def qualified_response():
    # ruleid: forbidden-status-code
    return responses.JSONResponse({"ok": False}, status_code=500)


def response_ok_positional():
    # ok: forbidden-status-code
    return JSONResponse({}, 404)


def conflict():
    # ok: forbidden-status-code
    raise HTTPException(status_code=409, detail="already exists")


def conflict_named():
    # ok: forbidden-status-code
    raise HTTPException(status_code=status.HTTP_409_CONFLICT, detail="already exists")


def not_found_positional():
    # ok: forbidden-status-code
    raise HTTPException(404, "missing")


def bad_request_status():
    # ok: forbidden-status-code
    return JSONResponse({"ok": False}, status_code=HTTPStatus.BAD_REQUEST)
