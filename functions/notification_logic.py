ALIASES = {
    '조선일보': ['chosun.com','조선일보'], '중앙일보':['joins.com','joongang.co.kr','joongangilbo.com','중앙일보'],
    '한겨레':['hani.co.kr','한겨레'], '연합뉴스':['yna.co.kr','연합뉴스'], '동아일보':['donga.com','동아일보'],
    '경향신문':['khan.co.kr','경향신문'], '한국경제':['hankyung.com','한국경제'], '매일경제':['mk.co.kr','매일경제'],
    'KBS':['kbs.co.kr','kbs'], 'MBC':['imbc.com','mbc.co.kr','mbc'], 'SBS':['sbs.co.kr','sbs'], 'YTN':['ytn.co.kr','ytn'],
}
def publisher_name(raw):
    key=str(raw).strip().lower().removeprefix('www.')
    for name, values in ALIASES.items():
        if any(key == v or key.endswith('.'+v) for v in values): return name.lower()
    return key

def string_set(settings, key):
    return {v for v in settings.get(key,[]) if isinstance(v,str)}

def filtered(issues, settings):
    include=string_set(settings,'selected_news_paths'); exclude=string_set(settings,'excluded_categories')
    pubs={publisher_name(v) for v in string_set(settings,'included_publishers')}
    blocked={publisher_name(v) for v in string_set(settings,'blocked_publishers')}
    result=[];seen=set()
    for issue in sorted(issues,key=lambda i:(-i.get('score',0),i.get('rank',0),i['id'])):
        paths=set(issue.get('tag_paths',[]))
        if include and not include.intersection(paths): continue
        if exclude.intersection(paths|{issue.get('category')}): continue
        if pubs or blocked:
            available={publisher_name(v) for v in (issue.get('publisher_stats') or issue.get('publishers',[]))}
            if not any(v not in blocked and (not pubs or v in pubs) for v in available): continue
        if issue['id'] not in seen:result.append(issue);seen.add(issue['id'])
        if len(result)==10:break
    return result

def change_events(current, previous, settings):
    if not previous: return []
    new=filtered(current,settings);old=filtered(previous,settings)
    if not old:return []
    ranks={i['id']:n for n,i in enumerate(old)}
    events=[]
    for n,i in enumerate(new):
        prior=ranks.get(i['id'])
        if n==0 and old[0]['id']!=i['id']: kind='1위 변경'
        elif prior is None:kind='TOP10 신규 진입'
        elif prior-n>=3:kind=f'순위 {prior-n}계단 상승'
        else:continue
        events.append((i['id'],kind,i.get('title','새 이슈')))
    return events
