import sys, re
sys.stdout.reconfigure(encoding='utf-8')

# Read source data
with open(r'C:\Users\Vahram.Davoyan\Downloads\Expenser_Full_Pending_Changes_v2_Prompt.md', 'r', encoding='utf-8') as f:
    prompt = f.read()

prompt_lines = prompt.split('\n')

# Extract category names
cat_rows = []
for line in prompt_lines:
    if line.startswith('| ') and '---' not in line and 'Armenian' not in line and 'Russian' not in line:
        parts = [p.strip() for p in line.split('|') if p.strip()]
        if len(parts) == 3 and not any(p.startswith('#') for p in parts):
            cat_rows.append(parts)
assert len(cat_rows) == 9, f'Expected 9 categories, got {len(cat_rows)}'

# Extract subcategories
subcats_text = prompt[prompt.find('Default subcategories:'):prompt.find('Acceptance:', prompt.find('Default subcategories:'))]
subcat_map = {}
current_cat_hy = None
for line in subcats_text.split('\n'):
    if line and not line.startswith('-') and not line.startswith('|') and not line.startswith('#') and '/' in line:
        parts = [p.strip() for p in line.split('/')]
        current_cat_hy = parts[0].rstrip(':')
        subcat_map[current_cat_hy] = []
    elif line.startswith('- ') and current_cat_hy:
        parts = [p.strip() for p in line[2:].split('/')]
        if len(parts) >= 3:
            subcat_map[current_cat_hy].append((parts[0], parts[1], parts[2]))

cat_var = ['catFood', 'catHousehold', 'catBills', 'catShopping', 'catTransport', 'catPets', 'catHealth', 'catFamily', 'catLeisure']
cat_icons = ['🍽️', '🏠', '💳', '🛍️', '🚗', '🐾', '💊', '👨‍👩‍👧', '🎉']

# Generate new SeedCallback
out = []
out.append('    private object SeedCallback : Callback() {')
out.append('        override fun onCreate(db: SupportSQLiteDatabase) {')
out.append('            val now = Instant.now().toEpochMilli()')
out.append('')
for var in cat_var:
    out.append(f'            val {var} = UUID.randomUUID().toString()')
out.append('')
out.append('            // Insert categories')
for i, (row, var, icon) in enumerate(zip(cat_rows, cat_var, cat_icons)):
    hy, ru, en = row
    order = i + 1
    line = f'            db.execSQL("INSERT INTO categories (id, name, nameRu, nameEn, sortOrder, isActive, icon, createdAt, updatedAt) VALUES (\'${{{var}}}\', \'{hy}\', \'{ru}\', \'{en}\', {order}, 1, \'{icon}\', $now, $now)")'
    out.append(line)
out.append('')
out.append('            // Insert subcategories')
for row, var in zip(cat_rows, cat_var):
    hy_cat = row[0]
    subs = subcat_map.get(hy_cat, [])
    for j, (hy, ru, en) in enumerate(subs):
        order = j + 1
        line = f'            db.execSQL("INSERT INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) VALUES (\'${{UUID.randomUUID()}}\', \'${{{var}}}\', NULL, \'{hy}\', \'{ru}\', \'{en}\', {order}, 1, $now, $now)")'
        out.append(line)
out.append('')
out.append('            // Places')
out.append('            data class PlaceSeed(val id: String, val name: String, val order: Int)')
out.append('            val placeYerevanCity = PlaceSeed(UUID.randomUUID().toString(), "Yerevan City", 1)')
out.append('            val placeSAS         = PlaceSeed(UUID.randomUUID().toString(), "SAS", 2)')
out.append('            val placeMG          = PlaceSeed(UUID.randomUUID().toString(), "MG", 3)')
out.append('            val placeUrartu      = PlaceSeed(UUID.randomUUID().toString(), "Urartu", 4)')
out.append('            val placePetak       = PlaceSeed(UUID.randomUUID().toString(), "Petak", 1)')
out.append('            val placeTaxi        = PlaceSeed(UUID.randomUUID().toString(), "Taxi", 1)')
out.append('            val placeFuel        = PlaceSeed(UUID.randomUUID().toString(), "Fuel station", 2)')
out.append('            val placeOther       = PlaceSeed(UUID.randomUUID().toString(), "Other", 1)')
out.append('            listOf(placeYerevanCity, placeSAS, placeMG, placeUrartu, placePetak, placeTaxi, placeFuel, placeOther).forEach { p ->')
out.append('                db.execSQL("INSERT INTO places (id, name, sortOrder, isActive, latitude, longitude, radiusMeters, aliases, autoDetectEnabled, createdAt, updatedAt) VALUES (\'${p.id}\', \'${p.name}\', ${p.order}, 1, NULL, NULL, 150, NULL, 1, $now, $now)")')
out.append('            }')
out.append('')
out.append('            // Category-place cross refs')
out.append('            data class Ref(val catId: String, val placeId: String)')
out.append('            listOf(')
out.append('                Ref(catFood, placeYerevanCity.id), Ref(catFood, placeSAS.id),')
out.append('                Ref(catFood, placeMG.id), Ref(catFood, placeUrartu.id),')
out.append('                Ref(catHousehold, placeUrartu.id), Ref(catHousehold, placePetak.id),')
out.append('                Ref(catTransport, placeTaxi.id), Ref(catTransport, placeFuel.id),')
out.append('                Ref(catPets, placeOther.id), Ref(catLeisure, placeOther.id),')
out.append('                Ref(catShopping, placeYerevanCity.id), Ref(catShopping, placeUrartu.id)')
out.append('            ).forEach { (catId, placeId) ->')
out.append('                db.execSQL("INSERT INTO category_place_cross_ref (categoryId, placeId, createdAt) VALUES (\'$catId\', \'$placeId\', $now)")')
out.append('            }')
out.append('')
out.append('            // Money sources')
out.append('            listOf(')
out.append('                Triple(UUID.randomUUID().toString(), "Kankhik", "CASH"),')
out.append('                Triple(UUID.randomUUID().toString(), "Master", "CARD"),')
out.append('                Triple(UUID.randomUUID().toString(), "Mamayi qart", "CARD")')
out.append('            ).forEachIndexed { i, (id, name, type) ->')
out.append('                db.execSQL("INSERT INTO money_sources (id, name, type, last4, note, sortOrder, isActive, createdAt, updatedAt) VALUES (\'$id\', \'$name\', \'$type\', NULL, NULL, ${i + 1}, 1, $now, $now)")')
out.append('            }')
out.append('')
out.append('            // Currencies')
out.append('            db.execSQL("INSERT INTO currencies (code, displayName, symbol, isActive, isDefault, isTemporary, sortOrder, createdAt, updatedAt) VALUES (\'AMD\', \'Armenian Dram\', \'\\u058A\', 1, 1, 0, 1, $now, $now)")')
out.append('            db.execSQL("INSERT INTO currencies (code, displayName, symbol, isActive, isDefault, isTemporary, sortOrder, createdAt, updatedAt) VALUES (\'USD\', \'US Dollar\', \'$\', 1, 0, 0, 2, $now, $now)")')
out.append('            db.execSQL("INSERT INTO currencies (code, displayName, symbol, isActive, isDefault, isTemporary, sortOrder, createdAt, updatedAt) VALUES (\'EUR\', \'Euro\', \'€\', 1, 0, 0, 3, $now, $now)")')
out.append('            db.execSQL("INSERT INTO currencies (code, displayName, symbol, isActive, isDefault, isTemporary, sortOrder, createdAt, updatedAt) VALUES (\'GEL\', \'Georgian Lari\', \'₾\', 1, 0, 0, 4, $now, $now)")')
out.append('            db.execSQL("INSERT INTO currencies (code, displayName, symbol, isActive, isDefault, isTemporary, sortOrder, createdAt, updatedAt) VALUES (\'RUB\', \'Russian Ruble\', \'₽\', 1, 0, 0, 5, $now, $now)")')
out.append('        }')
out.append('    }')
out.append('}')

print(f'Generated {len(out)} lines')

# Read AppDatabase.kt
db_path = r'C:\BlitzBank_android_app\Expenser\app\src\main\java\com\davoyans\expenser\data\db\AppDatabase.kt'
with open(db_path, 'r', encoding='utf-8') as f:
    db_content = f.read()

# Find SeedCallback start and end
seed_start = db_content.find('    private object SeedCallback : Callback() {')
if seed_start == -1:
    print('ERROR: Could not find SeedCallback start')
    sys.exit(1)

# Brace count to find end
pos = seed_start
brace_depth = 0
seed_end = -1
for i in range(seed_start, len(db_content)):
    c = db_content[i]
    if c == '{':
        brace_depth += 1
    elif c == '}':
        brace_depth -= 1
        if brace_depth == 0:
            seed_end = i + 1
            break

if seed_end == -1:
    print('ERROR: Could not find SeedCallback end')
    sys.exit(1)

print(f'SeedCallback section: chars {seed_start} to {seed_end}')

# Build new content
new_seed = '\n'.join(out)
new_content = db_content[:seed_start] + new_seed + '\n'

with open(db_path, 'w', encoding='utf-8') as f:
    f.write(new_content)

print('Done! Patched AppDatabase.kt successfully')
