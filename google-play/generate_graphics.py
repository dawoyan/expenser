"""
Generate Google Play Store graphics for Expenser.
Run: py -3 generate_graphics.py
"""
from PIL import Image, ImageDraw, ImageFont
import os

OUT = os.path.join(os.path.dirname(__file__), "graphics")
os.makedirs(OUT, exist_ok=True)

# Colors — brand blue from ic_launcher_background.xml #1565C0
BG_DARK = (15, 20, 35)
BG_MID  = (20, 28, 50)
ACCENT  = (21, 101, 192)   # #1565C0 brand blue
ACCENT2 = (79, 155, 120)   # green for positive amounts
WHITE   = (255, 255, 255)
LIGHT   = (210, 225, 255)
GREY    = (130, 145, 175)
CARD    = (25, 35, 65)
GOLD    = (255, 214, 0)    # coin color


def rounded_rect(draw, xy, radius, fill):
    x0, y0, x1, y1 = xy
    draw.rounded_rectangle([x0, y0, x1, y1], radius=radius, fill=fill)


def bar(draw, x, y, w, h, fill, radius=4):
    rounded_rect(draw, [x, y, x+w, y+h], radius, fill)


def circle(draw, cx, cy, r, fill):
    draw.ellipse([cx-r, cy-r, cx+r, cy+r], fill=fill)


# ─────────────────────────────────────────────
# 1. APP ICON  512×512
# ─────────────────────────────────────────────
def make_icon():
    """Render the wallet+coin icon exactly as defined in ic_launcher_foreground.xml.
    108dp viewport scaled to 512px. Background #1565C0."""
    SIZE = 512
    VPORT = 108.0
    sc = lambda v: v * SIZE / VPORT

    img = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)

    # Background: #1565C0, slight rounding (Play Store applies its own mask)
    draw.rounded_rectangle([0, 0, SIZE-1, SIZE-1], radius=int(sc(10)), fill="#1565C0")

    # Wallet body: [28,48]->[82,84] corner r=6, white
    draw.rounded_rectangle([sc(28), sc(48), sc(82), sc(84)], radius=int(sc(6)), fill="#FFFFFF")
    # Opening strip top of wallet: [28,48]->[82,54], light green
    draw.rectangle([sc(28), sc(48), sc(82), sc(54)], fill="#C8E6C9")
    # Card pocket: [34,60]->[60,72] corner r=2
    draw.rounded_rectangle([sc(34), sc(60), sc(60), sc(72)], radius=int(sc(2)), fill="#A5D6A7")

    # Coin: center (72,38) r=12, gold
    cx, cy, cr = sc(72), sc(38), sc(12)
    draw.ellipse([cx-cr, cy-cr, cx+cr, cy+cr], fill="#FFD600")

    # $ vertical bar
    bw = max(2, int(sc(0.6)))
    mid_x = sc(71.75 + 0.25)
    draw.rectangle([mid_x-bw, sc(31), mid_x+bw, sc(45)], fill="#E65100")
    # $ top curve
    draw.rounded_rectangle([sc(69), sc(33), sc(75.5), sc(36.5)], radius=int(sc(1.5)), fill="#E65100")
    # $ middle
    draw.rounded_rectangle([sc(68.5), sc(37.5), sc(75.5), sc(39.5)], radius=int(sc(1)), fill="#E65100")
    # $ bottom curve
    draw.rounded_rectangle([sc(68.5), sc(41), sc(75), sc(44.5)], radius=int(sc(1.5)), fill="#E65100")

    img.save(os.path.join(OUT, "icon_512.png"))
    print("  icon_512.png")


# ─────────────────────────────────────────────
# 2. FEATURE GRAPHIC  1024×500
# ─────────────────────────────────────────────
def make_feature():
    W, H = 1024, 500
    img = Image.new("RGB", (W, H), BG_DARK)
    draw = ImageDraw.Draw(img)

    # Gradient: dark blue-navy left → brand blue right
    for i in range(W):
        r = int(10 + (21-10)*i/W)
        g = int(15 + (101-15)*i/W)
        b = int(30 + (192-30)*i/W)
        draw.line([(i, 0), (i, H)], fill=(r, g, b))

    # Left panel: app name + tagline
    try:
        font_big  = ImageFont.truetype("arial.ttf", 72)
        font_mid  = ImageFont.truetype("arial.ttf", 32)
        font_small= ImageFont.truetype("arial.ttf", 24)
    except Exception:
        font_big  = ImageFont.load_default()
        font_mid  = font_big
        font_small= font_big

    draw.text((60, 140), "Expenser", font=font_big, fill=WHITE)
    draw.text((62, 230), "Track every dram.", font=font_mid, fill=LIGHT)
    draw.text((62, 278), "AMD · USD · GEL", font=font_small, fill=GREY)

    # Accent line
    draw.rectangle([60, 120, 64, 310], fill=ACCENT)

    # Right panel: mini chart illustration
    chart_x = 560
    chart_y = 80
    chart_w = 400
    chart_h = 340

    # Chart card background
    rounded_rect(draw, [chart_x, chart_y, chart_x+chart_w, chart_y+chart_h], 20, CARD)

    # Donut arcs
    cx, cy, r_out, r_in = chart_x+160, chart_y+180, 100, 55
    segments = [
        (0,   130, (21, 101, 192)),
        (130, 220, (79, 155, 120)),
        (220, 290, (230, 120, 60)),
        (290, 360, (255, 214,   0)),
    ]
    for start, end, color in segments:
        draw.arc([cx-r_out, cy-r_out, cx+r_out, cy+r_out], start, end, fill=color, width=35)

    # Legend dots
    legend_items = [("Food", (21,101,192)), ("Home", (79,155,120)), ("Transport", (230,120,60)), ("Other", (255,214,0))]
    lx, ly = chart_x+290, chart_y+110
    for label, color in legend_items:
        circle(draw, lx+8, ly+8, 7, color)
        draw.text((lx+22, ly), label, font=font_small, fill=LIGHT)
        ly += 36

    # Bottom mini bars
    bx = chart_x + 20
    by = chart_y + chart_h - 10
    heights = [60, 90, 45, 110, 75, 95, 55, 80, 100, 65]
    bar_w = 28
    for i, bh in enumerate(heights):
        color = ACCENT if i == 7 else (35, 55, 95)
        draw.rectangle([bx + i*34, by - bh, bx + i*34 + bar_w, by], fill=color)

    # Amount badge
    rounded_rect(draw, [chart_x+220, chart_y+30, chart_x+380, chart_y+70], 12, ACCENT)
    draw.text((chart_x+235, chart_y+38), "85,400 AMD", font=font_small, fill=WHITE)

    img.save(os.path.join(OUT, "feature_graphic_1024x500.png"))
    print("  feature_graphic_1024x500.png")


# ─────────────────────────────────────────────
# 3. PHONE SCREENSHOTS  1080×1920
# Each screenshot simulates a key app screen
# ─────────────────────────────────────────────
PHONE_W, PHONE_H = 1080, 1920
STATUS_H = 80
NAV_H    = 140

def phone_base():
    img = Image.new("RGB", (PHONE_W, PHONE_H), BG_DARK)
    draw = ImageDraw.Draw(img)
    # status bar
    draw.rectangle([0, 0, PHONE_W, STATUS_H], fill=(10, 10, 20))
    draw.text((40, 28), "9:41", fill=WHITE, font=ImageFont.load_default())
    # nav bar
    draw.rectangle([0, PHONE_H-NAV_H, PHONE_W, PHONE_H], fill=(10, 10, 20))
    # nav pill
    rounded_rect(draw, [PHONE_W//2-60, PHONE_H-40, PHONE_W//2+60, PHONE_H-20], 10, (80, 80, 100))
    return img, draw


def load_fonts():
    try:
        return {
            "title":  ImageFont.truetype("arialbd.ttf", 52),
            "head":   ImageFont.truetype("arialbd.ttf", 40),
            "body":   ImageFont.truetype("arial.ttf",   34),
            "small":  ImageFont.truetype("arial.ttf",   28),
            "tiny":   ImageFont.truetype("arial.ttf",   24),
        }
    except Exception:
        d = ImageFont.load_default()
        return {"title": d, "head": d, "body": d, "small": d, "tiny": d}


def bottom_nav(draw, fonts, active_idx):
    tabs = ["Expenses", "Add", "To Pay", "Reports", "Settings"]
    icons = ["≡", "+", "⏰", "📊", "⚙"]
    tab_w = PHONE_W // len(tabs)
    y = PHONE_H - NAV_H
    for i, (tab, icon) in enumerate(zip(tabs, icons)):
        cx = i * tab_w + tab_w // 2
        color = ACCENT if i == active_idx else GREY
        draw.text((cx - 10, y + 20), icon, font=fonts["small"], fill=color)
        draw.text((cx - len(tab)*8, y + 68), tab, font=fonts["tiny"], fill=color)


def top_bar(draw, fonts, title, has_back=False):
    y = STATUS_H
    draw.rectangle([0, y, PHONE_W, y+100], fill=BG_MID)
    draw.text((60 if has_back else 40, y+28), title, font=fonts["head"], fill=WHITE)
    if has_back:
        draw.text((20, y+28), "←", font=fonts["head"], fill=WHITE)


def rtext(draw, text, right_x, y, font, fill):
    """Draw text right-aligned so it ends at right_x."""
    w = draw.textlength(text, font=font)
    draw.text((right_x - w, y), text, font=font, fill=fill)


def dot_icon(draw, cx, cy, color):
    circle(draw, cx, cy, 26, color)

CAT_COLORS = [
    (21, 101, 192),   # blue
    (79, 155, 120),   # green
    (230, 120, 60),   # orange
    (200, 80, 80),    # red
    (130, 80, 200),   # purple
    (255, 180, 0),    # yellow
    (60, 160, 200),   # cyan
]


# Screenshot 1: Expense List
def make_screenshot_expenses(fonts):
    img, draw = phone_base()
    top_bar(draw, fonts, "Expenses — June 2026")

    # Month summary strip
    sy = STATUS_H + 108
    rounded_rect(draw, [20, sy, PHONE_W-20, sy+90], 14, CARD)
    draw.text((40, sy+16), "June total:", font=fonts["small"], fill=GREY)
    draw.text((40, sy+48), "154,200 AMD", font=fonts["head"], fill=WHITE)
    rtext(draw, "38 expenses", PHONE_W-30, sy+52, fonts["small"], GREY)

    expenses = [
        ("Supermarket",  "Groceries",   "-18,500 AMD", 0),
        ("Cafe Central", "Food & Drink", "-3,200 AMD",  1),
        ("Yerevan Metro","Transport",    "-100 AMD",    2),
        ("Medicor",      "Health",       "-12,000 AMD", 3),
        ("Amazon",       "Shopping",     "-45 USD",     4),
        ("Electricity",  "Utilities",    "-8,900 AMD",  5),
        ("Gym",          "Sport",        "-15,000 AMD", 6),
        ("Pharmacy",     "Health",       "-4,500 AMD",  3),
        ("SAS Market",   "Groceries",    "-22,100 AMD", 0),
        ("Netflix",      "Entertainment","-5 USD",      4),
    ]

    y = sy + 106
    for place, cat, amount, ci in expenses:
        if y + 102 > PHONE_H - NAV_H - 10:
            break
        rounded_rect(draw, [20, y, PHONE_W-20, y+96], 14, CARD)
        dot_icon(draw, 66, y+48, CAT_COLORS[ci % len(CAT_COLORS)])
        draw.text((112, y+12), place, font=fonts["body"], fill=WHITE)
        draw.text((112, y+56), cat, font=fonts["small"], fill=GREY)
        rtext(draw, amount, PHONE_W-28, y+22, fonts["head"], (220, 100, 100))
        y += 110

    bottom_nav(draw, fonts, active_idx=0)
    img.save(os.path.join(OUT, "screenshots", "01_expense_list.png"))
    print("  screenshots/01_expense_list.png")


# Screenshot 2: Add Expense
def make_screenshot_add(fonts):
    img, draw = phone_base()
    top_bar(draw, fonts, "Add Expense", has_back=True)

    y = STATUS_H + 112

    def field(label, value, yy, hint=False):
        draw.text((36, yy), label, font=fonts["tiny"], fill=GREY)
        rounded_rect(draw, [20, yy+28, PHONE_W-20, yy+108], 12, CARD)
        draw.text((40, yy+44), value, font=fonts["body"], fill=GREY if hint else WHITE)

    field("Amount *", "18,500 AMD", y);              y += 126
    field("Category *", "Groceries", y);             y += 126
    field("Subcategory", "Vegetables & Fruits", y);  y += 126
    field("Place", "Green Market", y);               y += 126
    field("Money Source", "Bank Card (Ameriabank)", y); y += 126
    field("Note", "tap to add a note", y, hint=True); y += 126

    # Date row
    rounded_rect(draw, [20, y, PHONE_W-20, y+68], 12, CARD)
    draw.text((40, y+18), "Jun 12, 2026  9:41", font=fonts["body"], fill=WHITE)
    rtext(draw, "Change", PHONE_W-32, y+22, fonts["small"], ACCENT)
    y += 84

    # Save button
    rounded_rect(draw, [30, y+10, PHONE_W-30, y+96], 22, ACCENT)
    sw = draw.textlength("Save Expense", font=fonts["head"])
    draw.text(((PHONE_W - sw) // 2, y+30), "Save Expense", font=fonts["head"], fill=WHITE)

    bottom_nav(draw, fonts, active_idx=1)
    img.save(os.path.join(OUT, "screenshots", "02_add_expense.png"))
    print("  screenshots/02_add_expense.png")


# Screenshot 3: Reports — Donut + by-category breakdown
def make_screenshot_reports(fonts):
    img, draw = phone_base()
    top_bar(draw, fonts, "Reports — June 2026")

    y = STATUS_H + 110

    # Currency tabs
    for i, (lbl, sel) in enumerate([("AMD",True),("USD",False),("GEL",False),("All",False)]):
        tx = 30 + i * 250
        if sel:
            rounded_rect(draw, [tx, y, tx+220, y+60], 30, ACCENT)
            draw.text((tx+60, y+14), lbl, font=fonts["body"], fill=WHITE)
        else:
            rounded_rect(draw, [tx, y, tx+220, y+60], 30, CARD)
            draw.text((tx+60, y+14), lbl, font=fonts["body"], fill=GREY)
    y += 80

    # Summary card
    rounded_rect(draw, [20, y, PHONE_W-20, y+110], 14, CARD)
    draw.text((36, y+14), "Total Spent", font=fonts["small"], fill=GREY)
    draw.text((36, y+48), "154,200 AMD", font=fonts["title"], fill=WHITE)
    rtext(draw, "38 expenses", PHONE_W-30, y+56, fonts["small"], GREY)
    y += 124

    # Donut
    rounded_rect(draw, [20, y, PHONE_W-20, y+360], 14, CARD)
    draw.text((36, y+18), "By Category", font=fonts["head"], fill=WHITE)
    cx2, cy2 = PHONE_W//2 - 100, y + 210
    arcs = [(0,130,ACCENT),(130,220,(79,155,120)),(220,290,(230,120,60)),(290,360,GOLD)]
    for s, e, c in arcs:
        draw.arc([cx2-100, cy2-100, cx2+100, cy2+100], s, e, fill=c, width=38)
    draw.text((cx2-42, cy2-28), "38", font=fonts["title"], fill=WHITE)
    draw.text((cx2-60, cy2+26), "expenses", font=fonts["tiny"], fill=GREY)

    # Legend (right of donut)
    cats = [("Groceries",ACCENT,"74,300"),("Home",(79,155,120),"34,000"),
            ("Transport",(230,120,60),"21,600"),("Other",GOLD,"24,300")]
    lx2, ly2 = cx2+140, y+100
    for lbl, col, amt in cats:
        circle(draw, lx2+10, ly2+12, 10, col)
        draw.text((lx2+28, ly2), lbl, font=fonts["small"], fill=LIGHT)
        draw.text((lx2+28, ly2+36), amt+" AMD", font=fonts["tiny"], fill=GREY)
        ly2 += 76
    y += 374

    # By-place mini card
    rounded_rect(draw, [20, y, PHONE_W-20, y+260], 14, CARD)
    draw.text((36, y+18), "By Place", font=fonts["head"], fill=WHITE)
    places_data = [("Supermarket",65),("Green Market",22),("SAS",13)]
    bar_y = y + 68
    for pname, pct in places_data:
        draw.text((36, bar_y), pname, font=fonts["small"], fill=LIGHT)
        bar_w2 = int((PHONE_W-120) * pct / 100)
        rounded_rect(draw, [36, bar_y+32, 36+bar_w2, bar_y+62], 8, ACCENT)
        rtext(draw, f"{pct}%", PHONE_W-30, bar_y+36, fonts["small"], GREY)
        bar_y += 80

    bottom_nav(draw, fonts, active_idx=3)
    img.save(os.path.join(OUT, "screenshots", "03_reports.png"))
    print("  screenshots/03_reports.png")


# Screenshot 4: Reports — Line Chart (Last 30 Days)
def make_screenshot_linechart(fonts):
    import math, random
    img, draw = phone_base()
    top_bar(draw, fonts, "Reports — Last 30 Days")

    y = STATUS_H + 110

    # Summary strip
    rounded_rect(draw, [20, y, PHONE_W-20, y+90], 14, CARD)
    draw.text((36, y+12), "May 14 — Jun 12", font=fonts["small"], fill=GREY)
    draw.text((36, y+46), "154,200 AMD", font=fonts["head"], fill=WHITE)
    rtext(draw, "avg 5,140/day", PHONE_W-30, y+52, fonts["small"], GREY)
    y += 108

    # Line chart card
    rounded_rect(draw, [20, y, PHONE_W-20, y+480], 14, CARD)
    draw.text((36, y+18), "Daily Spending", font=fonts["head"], fill=WHITE)

    cl = 60; ct = y + 76; cw = PHONE_W - 120; ch = 320
    random.seed(42)
    vals = [max(500, 8000 + int(math.sin(i*0.45)*4500) + random.randint(-2000,2500)) for i in range(30)]
    mv = max(vals)
    pts = [(cl + int(i*(cw/29)), ct + ch - int(v/mv*ch)) for i,v in enumerate(vals)]

    # Fill
    fp = [(cl, ct+ch)] + pts + [(cl+cw, ct+ch)]
    draw.polygon(fp, fill=(21, 101, 192, 80))
    # Line
    for i in range(len(pts)-1):
        draw.line([pts[i], pts[i+1]], fill=ACCENT, width=5)
    # Peak
    pi = vals.index(mv)
    circle(draw, pts[pi][0], pts[pi][1], 12, WHITE)
    circle(draw, pts[pi][0], pts[pi][1], 6, ACCENT)
    label = f"{mv//1000}K AMD"
    lw = draw.textlength(label, font=fonts["tiny"])
    lbx = min(pts[pi][0] - lw//2, cl+cw-lw-10)
    rounded_rect(draw, [lbx-6, pts[pi][1]-46, lbx+lw+6, pts[pi][1]-14], 6, ACCENT)
    draw.text((lbx, pts[pi][1]-44), label, font=fonts["tiny"], fill=WHITE)
    # X labels
    for i in [0, 7, 14, 21, 29]:
        lbl = f"Jun {i+1}" if i > 0 else "May 14"
        lw2 = draw.textlength(lbl, font=fonts["tiny"])
        draw.text((pts[i][0]-lw2//2, ct+ch+8), lbl, font=fonts["tiny"], fill=GREY)

    y += 494

    # Highest / lowest / avg chips
    chip_data = [("Highest", f"{mv//1000}K AMD", ACCENT),
                 ("Lowest",  f"{min(vals)//1000}K AMD", (79,155,120)),
                 ("Average", "5.1K AMD", GREY)]
    chip_x = 20
    for clabel, cval, ccol in chip_data:
        cw2 = (PHONE_W - 60) // 3
        rounded_rect(draw, [chip_x, y, chip_x+cw2, y+100], 12, CARD)
        draw.text((chip_x+16, y+12), clabel, font=fonts["tiny"], fill=GREY)
        draw.text((chip_x+16, y+48), cval, font=fonts["small"], fill=ccol)
        chip_x += cw2 + 10

    bottom_nav(draw, fonts, active_idx=3)
    img.save(os.path.join(OUT, "screenshots", "04_line_chart.png"))
    print("  screenshots/04_line_chart.png")


# Screenshot 5: Settings
def make_screenshot_settings(fonts):
    img, draw = phone_base()
    top_bar(draw, fonts, "Settings")

    y = STATUS_H + 110

    sections = [
        ("DATA", [
            (ACCENT,          "Categories",    "8 active categories"),
            ((79,155,120),    "Subcategories", "Organize within categories"),
            ((230,120,60),    "Places",        "5 saved locations"),
            ((200,80,80),     "Money Sources", "3 sources: cash, card, wallet"),
            (GOLD,            "Currencies",    "AMD, USD, GEL"),
        ]),
        ("EXPORT", [
            ((60,160,200),    "Export CSV",    "Full history to spreadsheet"),
            ((130,80,200),    "Auto Export",   "Scheduled Google Drive backup"),
            ((79,155,120),    "Import CSV",    "Bulk import from file"),
        ]),
    ]

    for section_title, items in sections:
        draw.text((36, y), section_title, font=fonts["tiny"], fill=GREY)
        y += 36
        for col, title, sub in items:
            rounded_rect(draw, [20, y, PHONE_W-20, y+100], 12, CARD)
            circle(draw, 66, y+50, 20, col)
            draw.text((104, y+12), title, font=fonts["body"], fill=WHITE)
            draw.text((104, y+58), sub, font=fonts["small"], fill=GREY)
            rtext(draw, ">", PHONE_W-36, y+26, fonts["head"], GREY)
            y += 112
        y += 18

    bottom_nav(draw, fonts, active_idx=4)
    img.save(os.path.join(OUT, "screenshots", "05_settings.png"))
    print("  screenshots/05_settings.png")


# Screenshot 6: Drill-down bottom sheet
def make_screenshot_drilldown(fonts):
    img, draw = phone_base()
    top_bar(draw, fonts, "Reports — June 2026")

    # Background (blurred reports screen — show category bars)
    y_bg = STATUS_H + 110
    cats_bg = [("Groceries",65,ACCENT),("Home",22,(79,155,120)),("Transport",13,(230,120,60))]
    rounded_rect(draw, [20, y_bg, PHONE_W-20, y_bg+90], 14, CARD)
    draw.text((36, y_bg+18), "154,200 AMD  |  38 expenses", font=fonts["small"], fill=(100,120,160))
    y_bg += 104
    for cn, cp, cc in cats_bg:
        rounded_rect(draw, [20, y_bg, PHONE_W-20, y_bg+86], 12, (18,25,45))
        draw.text((36, y_bg+10), cn, font=fonts["small"], fill=(70,90,130))
        bw3 = int((PHONE_W-120)*cp/100)
        rounded_rect(draw, [36, y_bg+42, 36+bw3, y_bg+70], 8, (30,50,100))
        y_bg += 92

    # Dim overlay
    overlay = Image.new("RGBA", (PHONE_W, PHONE_H), (5, 8, 20, 160))
    img = Image.alpha_composite(img.convert("RGBA"), overlay).convert("RGB")
    draw = ImageDraw.Draw(img)

    # Bottom sheet
    sy = PHONE_H - NAV_H - 820
    rounded_rect(draw, [0, sy, PHONE_W, PHONE_H-NAV_H], 36, BG_MID)
    # Handle bar
    rounded_rect(draw, [PHONE_W//2-60, sy+16, PHONE_W//2+60, sy+28], 6, (60,70,100))

    # Header
    circle(draw, 52, sy+88, 26, ACCENT)
    draw.text((88, sy+58), "Groceries", font=fonts["title"], fill=WHITE)
    draw.text((88, sy+118), "14 expenses", font=fonts["small"], fill=GREY)
    rtext(draw, "74,300 AMD", PHONE_W-30, sy+72, fonts["head"], (150,220,150))

    draw.rectangle([30, sy+162, PHONE_W-30, sy+164], fill=(40,50,80))

    rows = [
        ("Jun 12", "Supermarket",  "18,500 AMD", "Vegetables"),
        ("Jun 10", "Green Market",  "9,200 AMD",  "Fruits"),
        ("Jun  8", "SAS Market",   "22,100 AMD", "Weekly shop"),
        ("Jun  5", "Supermarket",  "14,500 AMD",  "Dairy"),
        ("Jun  2", "Karas Market", "10,000 AMD",  "Bakery"),
        ("May 30", "Supermarket",   "4,500 AMD",  ""),
    ]
    ry = sy + 178
    for date, place, amt, note in rows:
        if ry + 80 > PHONE_H - NAV_H - 10:
            break
        draw.text((30, ry+6), date, font=fonts["tiny"], fill=GREY)
        draw.text((190, ry+6), place, font=fonts["body"], fill=WHITE)
        if note:
            draw.text((190, ry+48), note, font=fonts["tiny"], fill=GREY)
        rtext(draw, amt, PHONE_W-28, ry+10, fonts["body"], (220,100,100))
        draw.rectangle([30, ry+76, PHONE_W-30, ry+78], fill=(35,45,75))
        ry += 90

    bottom_nav(draw, fonts, active_idx=3)
    img.save(os.path.join(OUT, "screenshots", "06_drilldown.png"))
    print("  screenshots/06_drilldown.png")


if __name__ == "__main__":
    print("Generating Expenser Google Play graphics...")
    fonts = load_fonts()
    make_icon()
    make_feature()
    make_screenshot_expenses(fonts)
    make_screenshot_add(fonts)
    make_screenshot_reports(fonts)
    make_screenshot_linechart(fonts)
    make_screenshot_settings(fonts)
    make_screenshot_drilldown(fonts)
    print("Done! Files in:", OUT)
