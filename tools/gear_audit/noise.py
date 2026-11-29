import re
PARTS=re.compile(r'(_blade$|_head$|_tip$|_studs$|_plating$|_edge$|_caps$|_face$|_seal$|_grip$|_limb$|^bowstring$|^maille$|^small_blade$|^broad_blade$|_plates$|_tines$|_jaws$|_ferrule$|_barrel$|_prod$|_broken$|_inventory$|_throwing$|_charging$|_blocking$|_hand$|_active$|_pulling_\d|_3d$|_empty$|_crumbs$|^tough_hide$|^beast_pelt$|^burrukai_plate$|_ingot$|^rubble_chitin$|^veiled_|^celestial_cap$|^murublight_cap$|lightning_rod$|^crab_claw$|^goldenrod$|^rainbow_jelly$|^serrated_shark_tooth$|^dropbear_claw$|^magic_conch$|^monkshood|^blade_poa$|^swordfish$|^pike$|^whale_oil$|^probe_circuit$|^raptor_claw$|^gingerbread_crumbs|^cannonball|cannonitem|stone_cannonball|incendiary|^balanced_feed$|_skewer$|^amberveil|veil_of_flames|risotto|curry|^impaler_spike$|^holy_lore|^mutant_skeleton_skull$|_sword_stone$|^sword_in_stone$|^gun-stock$|^dart$|^cannonball$|^spell_|^holy_book|^school_mask|^arsenal_frost_lance$|^lobster_tail$|^bore_rod$|^brine_rod$|^uranium_rod|^polymer_plate$|^totem_of_possession$|^dark_tatters$|^mail_sheet$|^mail_ring$|knight_long_sword_handle)')
KEEP_EXC={'tide_blade','steel_blade','knight_long_sword_blade'}
def noise(i):
    n=i.split(':')[1]
    if '.' in n and not i.startswith('weaponmod:'): return True
    if i.startswith('weaponmod:') and n.count('.')>1: return True
    if n in KEEP_EXC and n!='knight_long_sword_blade': return False
    return bool(PARTS.search(n))
