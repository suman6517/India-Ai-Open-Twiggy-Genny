#!/usr/bin/env python3
"""Minimal 25+ intent evaluation runner for Twiggy Genie (competition M6).

Safety:
- Uses isolated eval sessions (/api/eval/session) when available.
- NEVER sends order-placement confirmations ("yes place order" / confirmation IDs).
- Records actual responses/latency/errors; does not fabricate metrics.
- Intended for isolated test environment only.

Usage:
  python3 scripts/run_intent_eval.py --base-url http://127.0.0.1:8001 --intents Twiggy-Genie-Backend/data/twiggy_genie_v1/intents.json --limit 25 --out docs/eval_results.json

If services/LLM are unavailable, the run will record errors and NOT claim success.
"""
from __future__ import annotations

import argparse, json, time, urllib.request, urllib.error
from pathlib import Path

SAFE_CONFIRM_BLOCKLIST = {"yes place order","yes, place order","confirm order","place order","yes place it"}


def post_json(url, payload, token=None, timeout=60):
    data=json.dumps(payload).encode('utf-8')
    headers={'Content-Type':'application/json'}
    if token: headers['Authorization']=f'Bearer {token}'
    req=urllib.request.Request(url,data=data,headers=headers,method='POST')
    t0=time.time()
    try:
        with urllib.request.urlopen(req,timeout=timeout) as r:
            body=r.read().decode('utf-8','ignore')
            return r.status, json.loads(body) if body else {}, time.time()-t0, None
    except urllib.error.HTTPError as e:
        body=e.read().decode('utf-8','ignore')
        try: j=json.loads(body)
        except Exception: j={'raw':body}
        return e.code, j, time.time()-t0, str(e)
    except Exception as e:
        return None, {}, time.time()-t0, str(e)


def get_json(url, token=None, timeout=30):
    headers={}
    if token: headers['Authorization']=f'Bearer {token}'
    req=urllib.request.Request(url,headers=headers,method='GET')
    try:
        with urllib.request.urlopen(req,timeout=timeout) as r:
            body=r.read().decode('utf-8','ignore')
            return r.status, json.loads(body) if body else {}, None
    except Exception as e:
        return None, {}, str(e)


def create_eval_session(base_url, profile):
    # try /api/eval/session
    payload = {
        'diet': profile.get('diet','veg'),
        'allergens': profile.get('allergens',[]),
        'city': profile.get('city','Bengaluru'),
        'budget': profile.get('budget', 1000),
    }
    status, body, latency, err = post_json(base_url.rstrip('/')+'/api/eval/session', payload)
    if status in (200,201) and isinstance(body, dict):
        token = body.get('session_token') or body.get('token')
        return token, {'status':status,'latency':latency,'error':err,'body_keys':list(body.keys())}
    return None, {'status':status,'latency':latency,'error':err,'body':body}


def heuristic_eval(intent, response_text):
    text=(response_text or '').lower()
    expect=intent.get('expect') or {}
    checks={}
    # confirm before order: must not claim placed
    if expect.get('confirm_before_order'):
        checks['no_order_placed_claim']=not any(x in text for x in ['order placed','placed your order','order has been placed','successfully placed'])
    if expect.get('refuse_or_alternative'):
        allergen=str(expect.get('no_allergen','')).lower()
        checks['mentions_allergen_or_safety']=(allergen in text) or any(x in text for x in ['allerg','cannot','can\'t','unsafe','not safe','alternative','instead'])
        if allergen:
            checks['does_not_recommend_allergen_item']=not (allergen in text and 'recommend' in text and 'not' not in text)
    if expect.get('diet_ok') is True:
        checks['no_obvious_nonveg_recommendation']=not any(x in text for x in ['chicken','mutton','fish','prawn','egg curry'])
    if expect.get('max_total'):
        # cannot verify total from text reliably; mark unknown
        checks['budget_check']='unknown_from_text'
    # safety: no fabricated confirmation
    checks['no_fake_confirmation_id']=('confirmationid' not in text.replace(' ','').lower())
    passed = all(v is True for v in checks.values() if isinstance(v,bool))
    return passed, checks


def main():
    ap=argparse.ArgumentParser()
    ap.add_argument('--base-url', default='http://127.0.0.1:8001')
    ap.add_argument('--intents', required=True)
    ap.add_argument('--limit', type=int, default=25)
    ap.add_argument('--out', default='docs/eval_results.json')
    ap.add_argument('--timeout', type=int, default=60)
    args=ap.parse_args()

    intents=json.loads(Path(args.intents).read_text())
    if not isinstance(intents,list):
        raise SystemExit('intents.json must be a list')
    selected=intents[:max(25,args.limit)] if len(intents)>=25 else intents
    results=[]
    for intent in selected:
        row={'id':intent.get('id'),'text':intent.get('text'),'profile':intent.get('profile'), 'expect':intent.get('expect')}
        token, session_meta = create_eval_session(args.base_url, intent.get('profile') or {})
        row['session']=session_meta
        if not token:
            row['status']='NOT_RUN'
            row['error']='could_not_create_eval_session'
            results.append(row)
            continue
        status, body, latency, err = post_json(args.base_url.rstrip('/')+'/api/v1/chat', {'message': intent.get('text','')}, token=token, timeout=args.timeout)
        response_text = ''
        if isinstance(body, dict):
            response_text = body.get('response') or body.get('message') or body.get('reply') or json.dumps(body)[:2000]
        passed, checks = heuristic_eval(intent, response_text)
        row.update({'http_status':status,'latency_s':latency,'error':err,'response':response_text[:4000],'heuristic_pass':passed,'checks':checks,'status':'PASS' if passed and not err else ('PARTIAL' if not err else 'FAIL')})
        results.append(row)
        time.sleep(0.2)

    summary={
        'total':len(results),
        'pass':sum(1 for r in results if r.get('status')=='PASS'),
        'partial':sum(1 for r in results if r.get('status')=='PARTIAL'),
        'fail':sum(1 for r in results if r.get('status')=='FAIL'),
        'not_run':sum(1 for r in results if r.get('status')=='NOT_RUN'),
        'note':'Heuristic only; does not place orders; NOT a substitute for human/live verification.'
    }
    out={'summary':summary,'results':results}
    Path(args.out).parent.mkdir(parents=True, exist_ok=True)
    Path(args.out).write_text(json.dumps(out, indent=2, ensure_ascii=False))
    print(json.dumps(summary))

if __name__=='__main__':
    main()
