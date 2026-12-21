"""HTTP smoke test against an already running ReceiptFlow service."""
import urllib.request, json, uuid
base="http://127.0.0.1:8097"
key=str(uuid.uuid4())
def req(path, body=None, method="GET"):
    h={"Idempotency-Key":key,"Content-Type":"application/json"}
    with urllib.request.urlopen(urllib.request.Request(base+path, data=json.dumps(body).encode() if body is not None else None,headers=h,method=method),timeout=5) as r:
        return r.status,json.loads(r.read())
payload={"merchant":"Rail Cafe","amountCents":1200,"currency":"EUR","taxCents":200,"primaryFails":True,"cardToken":"SYNTHETIC-SECRET"}
before=req("/metrics")[1]
status, receipt=req("/receipts",payload,"POST")
assert status==201 and receipt["provider"]=="FALLBACK" and "SYNTHETIC-SECRET" not in json.dumps(receipt)
assert req("/receipts",payload,"POST")[0]==200
assert req("/worker/"+key+"?fail=true",method="POST")[1]["state"]=="PENDING"
assert req("/worker/"+key,method="POST")[1]["state"]=="DONE"
assert req("/worker/"+key,method="POST")[1]["attempts"]==2
after=req("/metrics")[1]
assert after["ledgerEntries"]==before["ledgerEntries"]+1
assert after["receipts"]==before["receipts"]+1
with urllib.request.urlopen(base+"/",timeout=5) as r:
    assert b"ReceiptFlow" in r.read()
print("HTTP smoke PASS: fallback, duplicate capture, rollback/retry, duplicate worker, one ledger entry, UI served")
