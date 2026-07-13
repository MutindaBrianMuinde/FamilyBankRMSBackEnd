#!/usr/bin/env python3
import os
import re
import subprocess
from collections import defaultdict

# Extensions to analyze
SOURCE_EXTENSIONS = {
    ".java", ".kt", ".groovy",
    ".js", ".ts", ".jsx", ".tsx",
    ".py", ".c", ".cpp", ".cc", ".h", ".hpp",
    ".cs", ".php", ".go", ".rs", ".swift", ".scala",
    ".sql", ".xml", ".yml", ".yaml"
}

def git_files():
    result = subprocess.run(
        ["git", "ls-files"],
        capture_output=True,
        text=True,
        check=True,
    )
    return [
        f for f in result.stdout.splitlines()
        if os.path.splitext(f)[1].lower() in SOURCE_EXTENSIONS
    ]

def git_blame(file):
    result = subprocess.run(
        ["git", "blame", "--line-porcelain", file],
        capture_output=True,
        text=True,
        check=True,
    )
    authors = []
    lines = []
    author = None
    for line in result.stdout.splitlines():
        if line.startswith("author "):
            author = line[7:]
        elif line.startswith("\t"):
            authors.append(author)
            lines.append(line[1:])
    return authors, lines

def remove_comments_and_clean(line: str, ext: str) -> str:
    """
    Removes comments based on file extension and returns cleaned line.
    Returns empty string for lines that become empty after cleaning.
    """
    line = line.strip()
    if not line:
        return ""

    ext = ext.lower()

    # Python, YAML, etc. — # comments
    if ext in {".py", ".yml", ".yaml"}:
        line = re.sub(r'#.*$', '', line)

    # SQL — -- comments
    elif ext == ".sql":
        line = re.sub(r'--.*$', '', line)

    # HTML/XML — <!-- --> comments
    elif ext in {".xml"}:
        line = re.sub(r'<!--.*?-->', '', line, flags=re.DOTALL)

    # C-style languages: // and /* */
    else:
        # Remove // comments
        line = re.sub(r'//.*$', '', line)
        # Remove /* */ comments (simple version)
        line = re.sub(r'/\*.*?\*/', '', line, flags=re.DOTALL)

    # Final cleanup: remove whitespace
    cleaned = re.sub(r'\s+', '', line)

    return cleaned

def main():
    characters = defaultdict(int)
    files = git_files()

    for file in files:
        try:
            ext = os.path.splitext(file)[1]
            authors, lines = git_blame(file)

            for author, line in zip(authors, lines):
                cleaned = remove_comments_and_clean(line, ext)
                if cleaned:  # Only count non-empty lines
                    characters[author] += len(cleaned)

        except subprocess.CalledProcessError:
            print(f"Skipping {file}")

    # Print ranking
    print("\n=== Developer Code Contribution Ranking (by characters) ===\n")
    print(f"{'Rank':<5} {'Author':<30} {'Characters':>12} {'Approx. Lines'}")
    print("-" * 65)

    ranking = sorted(
        characters.items(),
        key=lambda x: x[1],
        reverse=True,
    )

    for i, (author, chars) in enumerate(ranking, 1):
        approx_lines = chars // 40  # rough estimate
        print(f"{i:<5} {author:<30} {chars:>12,} {approx_lines:>12,}")

if __name__ == "__main__":
    main()
