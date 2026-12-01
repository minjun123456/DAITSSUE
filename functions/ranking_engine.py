from __future__ import annotations

import hashlib
import html
import json
import math
import re
from collections import defaultdict
from datetime import datetime, timedelta, timezone
from difflib import SequenceMatcher
from pathlib import Path
from urllib.parse import urlparse, parse_qsl, urlencode

CATALOG = json.loads(Path(__file__).with_name('category_catalog.json').read_text(encoding='utf-8'))
CATEGORY_LIST = [c['name'] for c in CATALOG['categories']]
STOPWORDS = {'속보','단독','오늘','뉴스','관련','기자','이번','정부','한국','대한민국','보도','발표',
             '있는','한다','했다','위한','대한','논란','기사','최근','진행','공개','시작','국내','업계','결과','주요','소식','새로운','신규','확산','이슈','화제','통해','예정','조치','계획','새','따르면'}
HOURS = 24
MAX_BOARD_ISSUES = 300
PUBLISHER_ALIASES = {
    'yna.co.kr':'연합뉴스', '연합뉴스':'연합뉴스',
    'mk.co.kr':'매일경제', '매일경제':'매일경제',
    'hankyung.com':'한국경제', '한국경제':'한국경제',
    'chosun.com':'조선일보', '조선일보':'조선일보',
    'donga.com':'동아일보', '동아일보':'동아일보',
    'joins.com':'중앙일보', 'joongang.co.kr':'중앙일보', '중앙일보':'중앙일보',
    'ytn.co.kr':'ytn', 'ytn':'ytn',
    'kbs.co.kr':'kbs', 'kbs':'kbs',
    'sbs.co.kr':'sbs', 'sbs':'sbs',
    'mbc.co.kr':'mbc', 'mbc':'mbc',
}

def publisher_key(value: str) -> str:
    raw = clean(value).lower().removeprefix('www.')
    return PUBLISHER_ALIASES.get(raw, raw)



def clean(value) -> str:
    value = html.unescape(str(value or ''))
    return re.sub(r'\s+', ' ', re.sub(r'<[^>]+>', ' ', value)).strip()


def norm(value) -> str:
    return re.sub(r'[^가-힣a-z0-9]+', '', clean(value).casefold())


def tokens(value) -> set[str]:
    return {x.casefold() for x in re.findall(r'[가-힣A-Za-z0-9]{2,}', clean(value))
            if x.casefold() not in STOPWORDS}


def normalize_url(url: str) -> str:
    p = urlparse(url or '')

    query = urlencode(sorted((k,v) for k,v in parse_qsl(p.query,keep_blank_values=True)
                             if not k.lower().startswith('utm_') and k.lower() not in {'fbclid','gclid','igshid'}))
    return p._replace(query=query, fragment='').geturl().rstrip('/')


def utc(value) -> datetime | None:
    if isinstance(value, datetime):
        dt = value
    else:
        try: dt = datetime.fromisoformat(str(value).replace('Z', '+00:00'))
        except (ValueError, TypeError): return None
    return dt.replace(tzinfo=timezone.utc) if dt.tzinfo is None else dt.astimezone(timezone.utc)


def keyword_in(text: str, keyword: str) -> bool:

    word = clean(keyword)
    if not word: return False
    if re.search(r'[A-Za-z]', word):
        return bool(re.search(r'(?<![A-Za-z0-9])' + re.escape(word) + r'(?![A-Za-z0-9])', text, re.I))
    return word in text


def has_any(text: str, keywords: list[str]) -> bool:
    return any(keyword_in(text, keyword) for keyword in keywords)


def classify_article(article: dict) -> set[str]:




    title = clean(article.get('title'))
    description = clean(article.get('description'))[:200]
    text = f'{title} {description}'
    paths: set[str] = set()
    for category in CATALOG['categories']:
        major = category['name']
        for group in category['groups']:
            matching_tags = [t['name'] for t in group['tags'] if not t.get('supplemental') and has_any(text, t['keywords'])]
            group_match = bool(matching_tags or has_any(text, group['keywords']))
            if not group_match: continue
            paths.update((major, f'{major}/{group["name"]}'))
            for tag in matching_tags:
                paths.add(f'{major}/{group["name"]}/{tag}')
    source_category = article.get('category')
    if not paths and source_category in CATEGORY_LIST:
        paths.add(source_category)

    for category in CATALOG['categories']:
        major = category['name']
        if major not in paths:
            continue
        for group in category['groups']:
            for tag in group['tags']:
                if tag.get('supplemental') and has_any(text, tag['keywords']):
                    group_path = f'{major}/{group["name"]}'
                    paths.update((group_path, f'{group_path}/{tag["name"]}'))
    return paths


def titles_match(a: str, b: str) -> bool:
    a_tokens, b_tokens = tokens(a), tokens(b)
    a_nums = {t for t in a_tokens if any(c.isdigit() for c in t)}
    b_nums = {t for t in b_tokens if any(c.isdigit() for c in t)}
    if a_nums and b_nums and not (a_nums & b_nums): return False
    intersection = len(a_tokens & b_tokens)
    if intersection < 2: return False
    overlap = intersection / max(1, min(len(a_tokens), len(b_tokens)))
    ratio = SequenceMatcher(None, norm(a), norm(b)).ratio()
    return ratio >= 0.78 or (overlap >= 0.77 and ratio >= 0.56)


def deduplicate(articles: list[dict], now: datetime) -> list[dict]:

    candidates = []
    cutoff = now - timedelta(hours=HOURS)
    for article in articles:
        published = utc(article.get('published_at'))
        if not published or not cutoff <= published <= now + timedelta(minutes=10): continue
        if not clean(article.get('title')) or not article.get('url'): continue
        candidates.append({**article, 'published_at':published, '_paths':classify_article(article)})
    candidates.sort(key=lambda a: a['published_at'], reverse=True)
    by_url: dict[str,dict] = {}
    by_title_publisher: dict[tuple[str,str],dict] = {}
    by_title_source: dict[str,dict] = {}
    unique = []
    for article in candidates:
        url = normalize_url(article['url'])
        title = norm(article['title'])
        publisher = publisher_key(article.get('publisher'))
        key = (title, publisher)
        verified_url = normalize_url(article.get('verified_url', ''))
        existing = by_url.get(url) or by_url.get(verified_url) or (by_title_publisher.get(key) if publisher else None)

        cross = by_title_source.get(title)
        if not existing and cross and cross.get('source') != article.get('source'):

            other = publisher_key(cross.get('publisher'))
            if publisher == other or not publisher or not other or publisher == 'unknown' or other == 'unknown':
                existing = cross
        if existing:
            existing['_paths'].update(article['_paths'])
            existing['_sources'].add(article.get('source',''))
            if existing.get('source') == 'google' and article.get('source') == 'naver':
                existing['url'] = article['url']
                existing['publisher'] = article['publisher']
                existing['source'] = 'naver'
            if not existing.get('verified_url') and len(clean(article.get('description'))) > len(clean(existing.get('description'))):
                existing['description'] = article['description']
            if article.get('link') and not existing.get('link'):
                existing['link'] = article['link']
            by_url[url] = existing
            if verified_url: by_url[verified_url] = existing
            if publisher: by_title_publisher[key] = existing
            continue
        article['_sources'] = {article.get('source','')}
        unique.append(article)
        by_url[url] = article
        if verified_url: by_url[verified_url] = article
        if publisher: by_title_publisher[key] = article
        by_title_source.setdefault(title, article)
    return unique


def cluster_articles(articles: list[dict]) -> list[list[dict]]:

    clusters: list[list[dict]] = []
    index: dict[str,set[int]] = defaultdict(set)
    for article in articles:
        article_tokens = tokens(article['title'])
        votes: dict[int,int] = defaultdict(int)
        for token in article_tokens:
            for idx in index.get(token, ()):
                votes[idx] += 1
        match_index = None
        for idx, shared in sorted(votes.items(),key=lambda x:x[1],reverse=True):
            if shared < 2: break
            if titles_match(clusters[idx][0]['title'],article['title']):
                match_index = idx
                break
        if match_index is None:
            match_index = len(clusters)
            clusters.append([article])
        else:
            clusters[match_index].append(article)
        for token in article_tokens:
            index[token].add(match_index)
    return clusters


def pick_title(articles: list[dict]) -> str:
    def quality(a):
        t=clean(a['title'])
        return (not t.endswith(('...', '…')), 12 <= len(t) <= 100, min(100,len(t)))
    return clean(max(articles,key=quality)['title'])


def issue_urls(articles):
    for article in articles:

        value = article.get('verified_url') or article.get('url')
        if value:
            yield normalize_url(value)


def find_stable_id(cluster: list[dict], title: str, history: dict, assigned: set[str]) -> str:
    urls=set(issue_urls(cluster)) | {normalize_url(a['url']) for a in cluster}
    matches=[]
    for issue_id, past in history.items():
        if issue_id in assigned: continue
        old_urls=set(past.get('urls',[]))
        common=len(old_urls & urls)
        if common:
            matches.append((common,issue_id))
    if matches:
        matches.sort(reverse=True)
        return matches[0][1]
    for issue_id,past in history.items():
        if issue_id not in assigned and titles_match(title,past.get('title','')):
            return issue_id

    anchor=min(normalize_url(a['url']) for a in cluster)
    return hashlib.sha256(('v5|'+anchor).encode()).hexdigest()[:24]


def score_parts(count:int, publishers:int, age_hours:float, growth_count:int, old_count:int) -> dict:

    volume=30*min(1,math.log1p(max(0,count))/math.log1p(12))
    diversity=25*min(1,math.log1p(max(0,publishers))/math.log1p(9))
    freshness=25*math.exp(-max(0,age_hours)/12.0)
    velocity=20*min(1,max(0,growth_count)/max(2,old_count))
    return {'coverage':round(volume,2),'publishers':round(diversity,2),
            'freshness':round(freshness,2),'velocity':round(velocity,2)}


def build_issues(raw_articles:list[dict],now:datetime,history:dict|None=None) -> tuple[list[dict],dict]:
    history=history or {}
    articles=deduplicate(raw_articles,now)
    grouped=cluster_articles(articles)
    issues=[]
    next_history={}
    assigned=set()
    for cluster in grouped:
        title=pick_title(cluster)
        stable_id=find_stable_id(cluster,title,history,assigned)
        assigned.add(stable_id)
        newest=max(a['published_at'] for a in cluster)
        urls=set(issue_urls(cluster)) | {normalize_url(a['url']) for a in cluster}
        past=history.get(stable_id,{})
        old_urls=set(past.get('urls',[]))
        gained=max(0,len(cluster)-int(past.get('count',len(cluster)))) if past else 0
        publisher_names={publisher_key(a.get('publisher','')) for a in cluster if clean(a.get('publisher'))}
        paths=set()
        sources=defaultdict(int)
        for a in cluster:
            paths.update(a['_paths'])
            for source in a['_sources']:
                sources[source]+=1
        majors=[name for name in CATEGORY_LIST if name in paths]
        if not majors: continue
        primary=max(majors,key=lambda major:(sum(1 for p in paths if p.startswith(major+'/')), -CATEGORY_LIST.index(major)))
        if '연예' in majors and has_any(title, ['코미디언', '개그맨', '개그우먼']):
            primary = '연예'
        parts=score_parts(len(cluster),len(publisher_names),(now-newest).total_seconds()/3600,
                          gained,int(past.get('count',0)))
        score=round(sum(parts.values()),2)
        sorted_cluster=sorted(cluster,key=lambda a:(clean(a['title']) == title, a['published_at']),reverse=True)
        excerpt=clean(sorted_cluster[0].get('description'))
        doc_articles=[{'title':clean(a['title']),'url':a['url'],'publisher':clean(a.get('publisher')),
                       'source':a.get('source',''),'published_at':a['published_at'],
                       **{k:a[k] for k in ('verified_url','image_status','image_url','body_key') if k in a},
                       **({'link':a['link']} if a.get('link') else {}),
                       **({'description':clean(a['description'])} if a.get('description') else {})}
                      for a in sorted_cluster[:60]]
        publisher_stats={}
        for a in cluster:
            name=clean(a.get('publisher')) or 'unknown'
            counts=publisher_stats.setdefault(name,{'count':0,'naver':0,'google':0})
            counts['count']+=1
            for source in a['_sources']:
                if source in ('naver','google'): counts[source]+=1
        issues.append({'publisher_stats':publisher_stats,'id':stable_id,'title':title,'category':primary,'tag_paths':sorted(paths),
                       'description':excerpt,'score':score,'score_parts':parts,
                       'article_count':len(cluster),'publisher_count':len(publisher_names),
                       'publishers':sorted(publisher_names)[:25],'source_counts':dict(sources),
                       'published_at':newest,'articles':doc_articles})
        next_history[stable_id]={'title':title,'urls':sorted(urls)[:40],
                                 'count':len(cluster),'seen_at':now.isoformat()}

    for issue_id,past in history.items():
        if issue_id in next_history: continue
        seen=utc(past.get('seen_at'))
        if seen and now-seen < timedelta(hours=48): next_history[issue_id]=past

    if len(next_history)>500:
        next_history=dict(sorted(next_history.items(),key=lambda kv:kv[1].get('seen_at',''),reverse=True)[:500])
    issues.sort(key=lambda issue:(-issue['score'],-issue['published_at'].timestamp(),issue['id']))
    for i,issue in enumerate(issues,1): issue['rank']=i


    chosen=set()
    for category in CATEGORY_LIST:
        category_issues = [issue['id'] for issue in issues if issue['category'] == category]
        chosen.update(category_issues[:25])
    for issue in issues:
        if len(chosen)>=MAX_BOARD_ISSUES: break
        chosen.add(issue['id'])
    return [x for x in issues if x['id'] in chosen][:MAX_BOARD_ISSUES],next_history


def public_issue(issue:dict) -> dict:

    return {k:issue[k] for k in ('id','title','category','tag_paths','description','score','score_parts',
                                  'article_count','publisher_count','publishers','source_counts','rank','publisher_stats')}
