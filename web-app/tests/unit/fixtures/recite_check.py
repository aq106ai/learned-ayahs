#!/usr/bin/env python3
"""The alignment core/reciteJudge.js's check() was ported from, and its golden vectors.

    python3 tests/unit/fixtures/recite_check.py    # rewrites recite_check.json beside this file

check() below is the original, kept as it was measured. The vectors are ayahs from the engine's
reference with random edits (seeded), so the port is compared on the kind of input it gets.
"""
import json
import random
from pathlib import Path

HERE = Path(__file__).resolve().parent
REFERENCE = HERE.parents[2] / "static" / "js" / "lib" / "recite" / "ref-v3.json"

OPEN, EXT, BAD = 1.0, 0.15, 0.5   # extra speech costs 1 + 0.15 a sound; a word is wrong at >= 50% sound errors
def check(heard, words):          # heard: phoneme symbols; words: expected phoneme strings, one per word
    h=[p for p in heard if p!="|"]; r=[(c,i) for i,w in enumerate(words) for c in w]
    n,m=len(h),len(r); INF=1e9
    brk=[j==0 or j==m or r[j-1][1]!=r[j][1] for j in range(m+1)]   # extra speech only between words
    D=[[INF]*(m+1) for _ in range(n+1)]; G=[[INF]*(m+1) for _ in range(n+1)]; F={}
    D[0][0]=0
    for i in range(n+1):
        for j in range(m+1):
            if brk[j] and i:
                a,b=D[i-1][j]+OPEN+EXT,G[i-1][j]+EXT; G[i][j]=min(a,b); F[("G",i,j)]="D" if a<=b else "G"
            best,mv=(D[i][j],None)
            if i and j:
                c=D[i-1][j-1]+(h[i-1]!=r[j-1][0])
                if c<best: best,mv=c,"s"
            if j and D[i][j-1]+1<best: best,mv=D[i][j-1]+1,"d"
            if i and D[i-1][j]+1<best: best,mv=D[i-1][j]+1,"i"
            if G[i][j]<best: best,mv=G[i][j],"g"
            D[i][j]=best; F[("D",i,j)]=mv
    err=[0]*len(words); ok=[0]*len(words); extra=[0]*(len(words)+1); i,j,s=n,m,"D"
    while i or j:
        if s=="G":
            extra[r[j][1] if j<m else len(words)]+=1; t=F[("G",i,j)]; i-=1; s=t; continue
        mv=F[("D",i,j)]
        if mv=="g": s="G"; continue
        if mv=="s": i-=1;j-=1; x=h[i]!=r[j][0]; err[r[j][1]]+=x; ok[r[j][1]]+=not x
        elif mv=="d": j-=1; err[r[j][1]]+=1
        else: i-=1; err[r[min(j,m-1)][1]]+=1
    bad=[k for k,w in enumerate(words) if err[k]/len(w)>=BAD]
    end=len(words)                 # an unsaid tail with nothing in its place is "stopped", not "wrong"
    while end and ok[end-1]==0 and end-1 in bad: end-=1
    if end<len(words) and extra[len(words)]+extra[end]<3: return [b+1 for b in bad if b<end],end
    return [b+1 for b in bad],len(words)   # wrong words (1-based), number of words reached


def edited(words, others, rng):
    """One recitation of `words`: as written, or with a word cut, swapped, repeated, and so on."""
    said = list(words)
    kind = rng.choice(["clean", "cut", "swap", "last", "stop", "repeat", "noise", "mixed"])
    if kind in ("cut", "mixed") and len(said) > 1:
        said.pop(rng.randrange(len(said)))
    if kind in ("swap", "mixed"):
        said[rng.randrange(len(said))] = rng.choice(others)
    if kind == "last":
        said[-1] = rng.choice(others)
    if kind == "stop":
        said = said[: rng.randrange(1, len(said) + 1)]
    if kind == "repeat":
        a = rng.randrange(len(said)); b = rng.randrange(a, len(said))
        said = said[: b + 1] + said[a:]
    heard = list("|".join(said))
    if kind in ("noise", "mixed"):
        for _ in range(rng.randrange(1, 6)):
            k = rng.randrange(len(heard))
            op = rng.choice("sdi")
            if op == "s": heard[k] = rng.choice("aiuAIUبتسمنلره")
            elif op == "d" and len(heard) > 1: heard.pop(k)
            else: heard.insert(k, rng.choice("aiuAIUبتسمنلره"))
    if kind == "stop" and rng.random() < 0.5:
        heard = heard[: max(1, len(heard) - rng.randrange(4))]
    return "".join(heard)


def main():
    rng = random.Random(20261222)
    ayahs = json.loads(REFERENCE.read_text(encoding="utf-8"))["ayahs"]
    short = [a["p"].split("|") for a in ayahs if 2 <= len(a["w"]) <= 14]
    cases = []
    for _ in range(300):
        words = rng.choice(short)
        heard = edited(words, rng.choice(short), rng)
        bad, reached = check(heard, words)
        cases.append({"heard": heard, "words": words, "bad": bad, "reached": reached})
    (HERE / "recite_check.json").write_text(
        "[\n" + ",\n".join(json.dumps(c, ensure_ascii=False) for c in cases) + "\n]\n", encoding="utf-8")
    print(len(cases), "cases,", sum(1 for c in cases if c["bad"]), "with a mistake")


if __name__ == "__main__":
    main()
