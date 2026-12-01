import json
import os
import re
import sys
import urllib.request

PROFILE = "shared/src/commonMain/composeResources/files/profile.json"
UA = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Safari/537.36"


def get(url, headers=None):
    request = urllib.request.Request(url, headers={"User-Agent": UA, **(headers or {})})
    with urllib.request.urlopen(request, timeout=30) as response:
        return response.read().decode("utf-8")


def fmt(n):
    # the same as formatCount in core/Format.kt with the English suffixes
    def short(value, unit, suffix):
        tenths = (value + unit // 20) // (unit // 10)
        return f"{tenths // 10}.{tenths % 10}{suffix}" if tenths < 100 and tenths % 10 else f"{(value + unit // 2) // unit}{suffix}"

    if n < 1_000:
        return str(n)
    return short(n, 1_000, "K") if n < 999_500 else short(n, 1_000_000, "M")


def parse(text):
    t = (text or "").strip().rstrip("+").replace(",", ".")
    mult = {"K": 1_000, "M": 1_000_000, "B": 1_000_000_000}.get(t[-1:].upper(), 1)
    try:
        return round(float(t[:-1] if mult > 1 else t) * mult)
    except ValueError:
        return None


def plural(n, one, few, many):
    if n % 10 == 1 and n % 100 != 11:
        return one
    return few if 2 <= n % 10 <= 4 and not 12 <= n % 100 <= 14 else many


def link(item, kind):
    return next((l["url"] for l in item.get("links", []) if l.get("type") == kind), None)


def stars(repo):
    token = os.environ.get("GITHUB_TOKEN")
    headers = {"Accept": "application/vnd.github+json", **({"Authorization": f"Bearer {token}"} if token else {})}
    return json.loads(get(f"https://api.github.com/repos/{repo}", headers))["stargazers_count"]


def installs(package):
    page = get(f"https://play.google.com/store/apps/details?id={package}&hl=en&gl=US")
    found = re.search(r">(\d+(?:\.\d+)?[KMB]?\+)</div><div[^>]*>Downloads<", page)
    return found.group(1) if found else None


def views(article_id):
    return json.loads(get(f"https://habr.com/kek/v2/articles/{article_id}/"))["statistics"]["reach"]


def habr_id(url):
    found = re.search(r"habr\.com/\w+/articles/(\d+)", url or "")
    return found.group(1) if found else None


def main():
    with open(PROFILE, encoding="utf-8") as f:
        profile = json.load(f)
    changes = []

    article_views = {}
    for article in profile.get("articles", []):
        article_id = habr_id(article.get("url"))
        if not article_id:
            continue
        try:
            count = views(article_id)
        except Exception as e:
            print(f"habr {article_id}: {e}", file=sys.stderr)
            continue
        article_views[article_id] = count
        if article.get("views") != fmt(count):
            changes.append(f"{article['url']}: views {article.get('views')} -> {fmt(count)}")
            article["views"] = fmt(count)

    for project in profile.get("projects", []):
        text = project.get("description", {})
        name = project.get("id")

        github = link(project, "github")
        if "stars" in project and github and "github.com/" in github:
            repo = "/".join(github.split("github.com/")[1].strip("/").split("/")[:2])
            try:
                count = stars(repo)
            except Exception as e:
                print(f"github {repo}: {e}", file=sys.stderr)
                count = None
            if count is not None:
                if project["stars"] != count:
                    changes.append(f"{name}: stars {project['stars']} -> {count}")
                    project["stars"] = count
                if "en" in text:
                    text["en"] = re.sub(r"\d+ stars on GitHub", f"{count} stars on GitHub", text["en"])
                if "ru" in text:
                    text["ru"] = re.sub(r"на GitHub \d+ (звезда|звезды|звёзд)", f"на GitHub {count} {plural(count, 'звезда', 'звезды', 'звёзд')}", text["ru"])

        play = link(project, "googleplay")
        package = re.search(r"[?&]id=([\w.]+)", play or "")
        if "downloads" in project and package:
            try:
                bucket = installs(package.group(1))
            except Exception as e:
                print(f"play {package.group(1)}: {e}", file=sys.stderr)
                bucket = None
            # Play shows install buckets, a smaller one means the page was parsed wrong
            if bucket and (parse(bucket) or 0) > (parse(project["downloads"]) or 0):
                changes.append(f"{name}: downloads {project['downloads']} -> {bucket}")
                project["downloads"] = bucket
                if "en" in text:
                    text["en"] = re.sub(r"\d+(?:\.\d+)?[KMB]?\+ installs", f"{bucket} installs", text["en"])
                thousands = re.fullmatch(r"(\d+)K\+", bucket)
                if thousands and "ru" in text:
                    k = int(thousands.group(1))
                    text["ru"] = re.sub(r"больше \d+ (тысячи|тысяч) установок", f"больше {k} {plural(k, 'тысячи', 'тысяч', 'тысяч')} установок", text["ru"])

        article_id = habr_id(link(project, "habr"))
        count = article_views.get(article_id)
        if count and count >= 1_000 and fmt(count).endswith("K") and "." not in fmt(count):
            k = int(fmt(count)[:-1])
            if "en" in text:
                text["en"] = re.sub(r"got \d+K views", f"got {k}K views", text["en"])
            if "ru" in text:
                text["ru"] = re.sub(r"набрала \d+ (тысячу|тысячи|тысяч) просмотров", f"набрала {k} {plural(k, 'тысячу', 'тысячи', 'тысяч')} просмотров", text["ru"])

    out = json.dumps(profile, indent=2, ensure_ascii=False) + "\n"
    with open(PROFILE, encoding="utf-8") as f:
        if f.read() == out:
            print("No changes.")
            return
    with open(PROFILE, "w", encoding="utf-8", newline="\n") as f:
        f.write(out)
    print("\n".join(changes) or "Only the numbers in descriptions changed.")
    summary = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary:
        with open(summary, "a", encoding="utf-8") as f:
            f.write("\n".join(f"- {c}" for c in changes) + "\n")


if __name__ == "__main__":
    main()
