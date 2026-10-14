import xlrd, sys

def dump(path):
    print("=" * 70)
    print("FILE:", path)
    try:
        wb = xlrd.open_workbook(path)
    except Exception as e:
        print("  ERROR opening:", e)
        return
    sh = wb.sheet_by_index(0)
    print("  sheet:", sh.name, "rows:", sh.nrows, "cols:", sh.ncols)
    for r in range(min(sh.nrows, 15)):
        cells = []
        for c in range(min(sh.ncols, 6)):
            v = sh.cell_value(r, c)
            cells.append("[%s%d]=%r" % (chr(65 + c), r + 1, v))
        print("  ", " | ".join(cells))

for p in sys.argv[1:]:
    dump(p)
