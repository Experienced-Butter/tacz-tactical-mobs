package com.example.tacztactical.core;

public enum Role {
    RIFLEMAN(WeaponCategory.MID), ASSAULTER(WeaponCategory.CLOSE), SHOTGUNNER(WeaponCategory.CLOSE),
    SNIPER(WeaponCategory.SNIPER), MACHINE_GUNNER(WeaponCategory.MACHINE_GUN),
    CAPTAIN(WeaponCategory.MID), BOUNTY_HUNTER(WeaponCategory.SNIPER);

    private final WeaponCategory defaultWeapon;

    Role(WeaponCategory defaultWeapon) { this.defaultWeapon = defaultWeapon; }

    public WeaponCategory defaultWeapon() { return defaultWeapon; }

    /** Bounty hunters are independent encounters, not squad specialists. */
    public boolean isSpecial() {
        return this == SNIPER || this == MACHINE_GUNNER || this == CAPTAIN;
    }

    public boolean needsWarningShot() { return this == SNIPER || this == BOUNTY_HUNTER; }
}
