import re
import time
from urllib.parse import urljoin, urlsplit, parse_qs

import requests
from bs4 import BeautifulSoup

AGENT = "DaitssueCommunity/1.0"
LIMIT = 50
SITES = {
    'dc': ('디시인사이드', 'https://gall.dcinside.com/board/lists/?id=dcbest', 'td.gall_tit a'),
    'theqoo': ('더쿠', 'https://theqoo.net/hot', 'td.title a, a.title_link, .title a'),
    'dogdrip': ('개드립', 'https://www.dogdrip.net/dogdrip', 'td.title a, a.ed.link-reset, .ed.board-list .title a, .title a'),
    'ruliweb': ('루리웹', 'https://bbs.ruliweb.com/best', 'a.subject, .subject a, a.title, .title a, li.post a.text_over'),
    'fmkorea': ('에펨코리아', 'https://www.fmkorea.com/best', 'a.hotdeal_var8, .title a, a.title'),
    'pann': ('네이트판', 'https://m.pann.nate.com/talk/talker', 'a.cnbox[href]'),
}


def allowed_hosts(key):
    return {"bbs.ruliweb.com", "m.ruliweb.com"} if key == "ruliweb" else {urlsplit(SITES[key][1]).hostname}


def canonical(key, href, base=None):
    _, board, _ = SITES[key]
    u = urlsplit(urljoin(base or board, href))
    if u.scheme != 'https' or u.hostname not in allowed_hosts(key) or u.username or u.password:
        return None
    q = parse_qs(u.query)
    if key == 'dc':
        n = q.get('no', [''])[0]
        if u.path.rstrip('/') == '/board/view' and q.get('id') == ['dcbest'] and n.isdigit():
            return f'https://gall.dcinside.com/board/view/?id=dcbest&no={n}'
    elif key == 'theqoo':
        m = re.fullmatch(r'/(?:hot/)?(\d+)/?', u.path)
        n = m.group(1) if m else q.get('document_srl', [''])[0] if q.get('mid', ['hot']) == ['hot'] else ''
        if n.isdigit(): return f'https://theqoo.net/hot/{n}'
        m = re.fullmatch(r'/hot/(?:page/\d+/)?(\d+)/?', u.path)
        if m: return f'https://theqoo.net/hot/{m.group(1)}'
    elif key == 'dogdrip':
        m = re.fullmatch(r'/(?:dogdrip/)?(\d+)/?', u.path)
        n = m.group(1) if m else q.get('document_srl', [''])[0] if q.get('mid') == ['dogdrip'] else ''
        if n.isdigit(): return f'https://www.dogdrip.net/{n}'
    elif key == 'ruliweb':
        m = re.fullmatch(r'/(?:[\w-]+/)*board/(\d+)/read/(\d+)/?', u.path)
        if m: return 'https://bbs.ruliweb.com' + u.path.rstrip('/')
    elif key == 'fmkorea':
        m = re.fullmatch(r'/(\d+)/?', u.path)
        n = m.group(1) if m else q.get('document_srl', [''])[0]
        if n.isdigit(): return f'https://www.fmkorea.com/{n}'
    elif key == 'pann':
        m = re.fullmatch(r'/talk/(\d+)/?', u.path)
        if m: return 'https://pann.nate.com/talk/' + m.group(1)
    return None


def parse(key, html, base=None, limit=LIMIT):
    soup = BeautifulSoup(html, 'html.parser')
    preferred = soup.select(SITES[key][2])

    links = preferred if key == 'pann' else list(preferred) + list(soup.select('a[href]'))
    found = {}
    for a in links:
        if not a.get('href'): continue
        url = canonical(key, a['href'], base)
        if not url or url in found: continue
        if key == 'ruliweb' and '/market/' in url: continue
        if any(re.search(r'(?:^|[-_\s])(?:notice|pinned)(?:$|[-_\s])', ' '.join(p.get('class', [])), re.I) for p in [a, *a.parents] if getattr(p, 'attrs', None) and (key != "theqoo" or p.name in ("a", "tr", "td"))):
            continue
        node = BeautifulSoup(str(a), 'html.parser')
        for child in node.select('.reply_numbox, .comment_count, .comment-count, .comment, .reply, .rep, .icon, .num_reply, .reply_count, .replycount, .comment_num, img, svg'):
            child.decompose()
        title = ' '.join(node.get_text(' ', strip=True).split())
        if key == 'pann':
            heading = a.select_one('.tit')
            if not heading: continue
            title = ' '.join(heading.stripped_strings)
        if not (1 if key == 'pann' else 3) <= len(title) <= 220 or re.fullmatch(r'[\d\s,\[\]()]+', title): continue
        if re.search(r'^(?:공지|광고|\[(?:공지|광고|핫딜|딜|이벤트)\])', title): continue
        if key == 'ruliweb' and re.fullmatch(r'H\d+', title, re.I): continue
        post = {'source': key, 'title': title, 'url': url}
        if key == 'dc':
            row = a.find_parent('tr')
            if row:
                num = row.select_one('.gall_num')
                if num and not num.get_text(strip=True).isdigit():
                    continue
                for field, selector in [('views', '.gall_count'), ('recommendations', '.gall_recommend')]:
                    cell = row.select_one(selector)
                    if cell:
                        value = cell.get_text(strip=True).replace(',', '')
                        if value.isdigit(): post[field] = int(value)
                cell = row.select_one('.gall_date')
                if cell: post['posted_at'] = cell.get('title') or cell.get_text(strip=True)
                cell = row.select_one('.reply_num, .reply_numbox')
                if cell:
                    value = re.sub(r'[^0-9]', '', cell.get_text(strip=True))
                    if value: post['comments'] = int(value)
        found[url] = post
    return list(found.values())[:limit]


def robots_allowed(text, url):

    groups = []
    agents, rules = [], []
    for raw in text.splitlines():
        line = raw.split('#', 1)[0].strip()
        if ':' not in line: continue
        k, v = (p.strip() for p in line.split(':', 1)); k = k.lower()
        if k == 'user-agent':
            if rules: groups.append((agents, rules)); agents, rules = [], []
            agents.append(v.lower())
        elif k in ('allow', 'disallow') and agents:
            rules.append((k, v))
    if agents: groups.append((agents, rules))
    ua = AGENT.split('/')[0].lower()
    matching = [(max(len(a) if a != '*' else 0 for a in aa if a == '*' or a in ua), rr) for aa, rr in groups if any(a == '*' or a in ua for a in aa)]
    if not matching: return True
    longest = max(n for n, _ in matching)
    u = urlsplit(url); path = u.path + ('?' + u.query if u.query else '')
    matches = []
    for score, rr in matching:
        if score != longest: continue
        for k, v in rr:
            if not v: continue
            end = v.endswith('$'); p = v[:-1] if end else v
            pattern = '^' + re.escape(p).replace(r'\*', '.*') + ('$' if end else '')
            if re.search(pattern, path): matches.append((len(p.replace('*','')), k == 'allow'))
    return max(matches)[1] if matches else True


def fetch(session, url):
    return session.get(url, timeout=(5, 12), allow_redirects=False)




ACTIVE = ('dc', 'theqoo', 'dogdrip', 'ruliweb', 'fmkorea', 'pann')


class FetchFailure(Exception):
    def __init__(self, reason, wait=1800):
        super().__init__(reason)
        self.wait = wait


def check_response(response, stage):
    from datetime import datetime, timezone
    from email.utils import parsedate_to_datetime
    code = response.status_code
    if code == 200:
        return
    wait = 3600 if code in (401, 403, 429) else 900
    header = response.headers.get('Retry-After', '')
    if header:
        try:
            seconds = int(header)
        except ValueError:
            try:
                seconds = int((parsedate_to_datetime(header) - datetime.now(timezone.utc)).total_seconds())
            except (ValueError, TypeError, OverflowError):
                seconds = 0
        wait = max(wait, seconds)
    raise FetchFailure(f'{stage}_http_{code}', wait)


def collect(key, session):
    url = SITES[key][1]
    visited = set()
    for _ in range(4):
        u = urlsplit(url)
        if u.scheme != 'https' or u.hostname not in allowed_hosts(key) or u.username or u.password or u.port not in (None, 443):
            raise FetchFailure('unexpected_redirect', 3600)
        if url in visited or re.search(r'login|captcha|challenge|verify|access.denied', url, re.I):
            raise FetchFailure('authentication_or_redirect', 3600)
        visited.add(url)
        robots = fetch(session, f'https://{u.hostname}/robots.txt')
        if robots.status_code == 200:
            if '<html' in robots.text[:1000].lower():
                raise FetchFailure('robots_unreadable', 3600)
            if not robots_allowed(robots.text, url):
                raise FetchFailure('robots_disallowed', 86400)
        elif robots.status_code not in (404, 410):
            check_response(robots, 'robots')
        time.sleep(2)
        r = fetch(session, url)
        if r.status_code in (301, 302, 303, 307, 308) and r.headers.get('Location'):
            url = urljoin(url, r.headers['Location'])
            continue
        check_response(r, 'board')
        if len(r.content) > 5_000_000:
            raise FetchFailure('response_too_large')
        rows = parse(key, r.content, url)
        if not rows:
            raise FetchFailure('no_posts_or_layout_changed')
        return rows
    raise FetchFailure('too_many_redirects', 3600)


def new_session():
    session = requests.Session()
    session.headers.update({'User-Agent': AGENT})
    return session
