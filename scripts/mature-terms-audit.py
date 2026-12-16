"""Family-safe dictionary, step 1: find mature senses in the pinned Kaikki (English Wiktionary) exports.

Plan: docs/plans/family-safe-dictionary.md. A sense is mature when Wiktionary labels it vulgar, offensive
or a slur, puts it under a sexual topic, or labels it slang/euphemistic/colloquial with a sexual or drug gloss.
"derogatory", "pejorative" or "offensive" alone is only a review candidate: they also mark ordinary
insults ("tonto") and contested entries. Inflected forms ("partes", plural of "parte") count as ordinary
meanings, so a plural never disappears because one slang sense was recorded for it.

Per word (folded, across all its entries) the audit reports:
  word    every sense is mature: the word leaves suggestions and translation targets
  senses  some senses are mature: the word stays, those senses go
  review  derogatory-only senses, for the owner to decide
Ordinary vocabulary ("cock" rooster, "pot" container) is never dropped as a word.

Run: python -I scripts/mature-terms-audit.py --cache <direct-dictionary-cache> [--lexicon <lexicon.sqlite>] [--langs es,en]
Writes docs/plans/family-safe/audit.json and docs/plans/family-safe/REVIEW.md.
"""
import argparse
import collections
import gzip
import json
import re
import sqlite3
import unicodedata
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
OUT = REPO / "docs" / "plans" / "family-safe"
LANGS = ["en", "es", "de", "hu", "fr", "it", "pt", "tr", "nl", "pl", "cs", "el", "ru", "hi", "ja", "la", "sa"]
REVIEW_FIRST = ["es", "en", "de", "hu"]

MATURE_TAGS = {"vulgar", "slur"}
SEX_TOPICS = {"sex", "sexuality", "pornography", "BDSM"}
LOOSE_TAGS = {"slang", "euphemistic", "colloquial"}
REVIEW_TAGS = {"derogatory", "pejorative", "offensive"}
SEX_RE = re.compile(r"\b(penis|vagina|vulva|testic\w*|scrot\w*|semen|sperm|copulat\w*|sexual intercourse|have sex|"
                    r"masturbat\w*|orgasm\w*|ejaculat\w*|erection|fellatio|cunnilingus|prostitut\w*|whore\w*|"
                    r"anus|buttocks|breasts?|nipples?|clitoris|pubic|genital\w*|homosexual\w*|lesbian\w*)\b", re.I)
DRUG_RE = re.compile(r"\b(marijuana|cannabis|hashish|cocaine|crack|heroin|methamphetamine|amphetamine|LSD|ecstasy|"
                     r"opium|narcotic\w*|joint|drug\w*|stoned|high on)\b", re.I)


def fold(s):
    return ''.join(c for c in unicodedata.normalize('NFD', s.lower())
                   if unicodedata.category(c) != 'Mn').replace('ß', 'ss').replace('ı', 'i').replace('’', "'")


def classify(sense):
    tags = set(sense.get("tags") or [])
    topics = set(sense.get("topics") or [])
    gloss = " ".join(sense.get("glosses") or sense.get("raw_glosses") or [])
    if tags & MATURE_TAGS or (("derogatory" in tags) and "ethnic" in tags):
        return "mature", "label: " + ",".join(sorted(tags & (MATURE_TAGS | {"derogatory", "ethnic"})))
    if topics & SEX_TOPICS:
        return "mature", "topic: " + ",".join(sorted(topics & SEX_TOPICS))
    if tags & LOOSE_TAGS:
        if SEX_RE.search(gloss):
            return "mature", "slang, sexual gloss"
        if DRUG_RE.search(gloss):
            return "mature", "slang, drug gloss"
    if tags & REVIEW_TAGS:
        return "review", "label: " + ",".join(sorted(tags & REVIEW_TAGS))
    return "ok", ""


def ranks(lexicon, lang):
    if not lexicon:
        return {}
    con = sqlite3.connect(f"file:{lexicon}?mode=ro", uri=True)
    out = {}
    for folded, rank in con.execute("select folded, min(rank) from vocabulary where language=? group by folded", (lang,)):
        out[folded] = rank
    return out


def audit(cache, lang, rank):
    path = Path(cache) / "kaikki" / f"en-{lang}.jsonl.gz"
    words = collections.defaultdict(lambda: {"total": 0, "mature": [], "review": [], "forms": set()})
    with gzip.open(path, "rt", encoding="utf-8") as h:
        for line in h:
            e = json.loads(line)
            word = e.get("word") or ""
            if not word or " " in word.strip():
                continue
            w = words[fold(word)]
            w["forms"].add(word)
            for s in e.get("senses") or []:
                if not (s.get("glosses") or s.get("raw_glosses")):
                    continue
                w["total"] += 1
                if "form-of" in (s.get("tags") or []) or s.get("form_of"):
                    continue
                kind, why = classify(s)
                if kind != "ok":
                    gloss = (s.get("glosses") or s.get("raw_glosses"))[0][:90]
                    w[kind].append({"gloss": gloss, "why": why, "pos": e.get("pos", "")})
    result = {"word": [], "senses": [], "review": []}
    for folded, w in words.items():
        if not w["total"]:
            continue
        row = {"folded": folded, "forms": sorted(w["forms"])[:3], "rank": rank.get(folded),
               "senses": w["total"], "mature": len(w["mature"]), "review": len(w["review"]),
               "examples": (w["mature"] or w["review"])[:3]}
        if w["mature"] and len(w["mature"]) == w["total"]:
            result["word"].append(row)
        elif w["mature"]:
            result["senses"].append(row)
        elif w["review"]:
            result["review"].append(row)
    for k in result:
        result[k].sort(key=lambda r: (r["rank"] is None, r["rank"] or 0, r["folded"]))
    return result


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--cache", required=True)
    ap.add_argument("--lexicon")
    ap.add_argument("--langs", default=",".join(LANGS))
    args = ap.parse_args()
    OUT.mkdir(parents=True, exist_ok=True)
    report = {"schema": 1, "rules": {"mature_tags": sorted(MATURE_TAGS), "sex_topics": sorted(SEX_TOPICS),
                                     "loose_tags_with_sex_or_drug_gloss": sorted(LOOSE_TAGS),
                                     "review_only": sorted(REVIEW_TAGS)}, "languages": {}}
    md = ["# Family-safe dictionary: audit for review", "",
          "Generated by `scripts/mature-terms-audit.py` from the pinned English-Wiktionary exports. "
          "Words are sorted by how common they are (AMK frequency rank; unranked last).", "",
          "- **Hidden words** (every meaning is mature): they stop being suggested or offered as translations.",
          "- **Hidden meanings** (the word stays, its mature meanings go).",
          "- **For your decision** (labelled only *derogatory*): kept unless you say otherwise.", "",
          "| Language | Hidden words | Words losing some meanings | For your decision |", "| --- | ---: | ---: | ---: |"]
    sections = []
    for lang in args.langs.split(","):
        path = Path(args.cache) / "kaikki" / f"en-{lang}.jsonl.gz"
        if not path.exists():
            print(lang, "no export, skipped")
            continue
        res = audit(args.cache, lang, ranks(args.lexicon, lang))
        report["languages"][lang] = {k: {"count": len(v), "items": v} for k, v in res.items()}
        md.append(f"| {lang} | {len(res['word'])} | {len(res['senses'])} | {len(res['review'])} |")
        print(lang, {k: len(v) for k, v in res.items()})
        if lang in REVIEW_FIRST:
            sec = [f"", f"## {lang}", ""]
            for kind, title, n in (("word", "Hidden words (most common first)", 40),
                                   ("senses", "Words that stay but lose mature meanings", 25),
                                   ("review", "For your decision: derogatory-only", 25)):
                sec += [f"### {title}", ""]
                for r in res[kind][:n]:
                    ex = "; ".join(f"{x['gloss']} ({x['why']})" for x in r["examples"][:2])
                    sec.append(f"- **{r['forms'][0]}** ({r['mature'] or r['review']}/{r['senses']}): {ex}")
                sec.append("")
            sections += sec
    (OUT / "audit.json").write_text(json.dumps(report, ensure_ascii=False, indent=1, default=list) + "\n", encoding="utf-8")
    (OUT / "REVIEW.md").write_text("\n".join(md + sections) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
