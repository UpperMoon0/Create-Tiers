package com.createtiers.api;

import com.createtiers.foundation.utility.UnresolvedTierIdentity;

/** Inactive persisted identity retained for a compatible pack rollback/migration. */
public interface IUnresolvedTierIdentity {
    UnresolvedTierIdentity createtiers$getUnresolvedIdentity();
}
