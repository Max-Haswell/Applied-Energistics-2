/*
 * This file is part of Applied Energistics 2. Copyright (c) 2013 - 2014, AlgorithmX2, All rights reserved. Applied
 * Energistics 2 is free software: you can redistribute it and/or modify it under the terms of the GNU Lesser General
 * Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any
 * later version. Applied Energistics 2 is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU Lesser General
 * Public License for more details. You should have received a copy of the GNU Lesser General Public License along with
 * Applied Energistics 2. If not, see <http://www.gnu.org/licenses/lgpl>.
 */

package appeng.me.energy;

import java.util.concurrent.atomic.AtomicLong;

import appeng.api.networking.energy.IEnergyWatcher;
import appeng.util.ItemSorters;

public class EnergyThreshold implements Comparable<EnergyThreshold> {

    private static final AtomicLong NEXT_ORDER = new AtomicLong();

    private final double Limit;
    private final IEnergyWatcher watcher;
    private final long order;

    public EnergyThreshold(final double lim, final IEnergyWatcher wat) {
        this.Limit = lim;
        this.watcher = wat;
        this.order = NEXT_ORDER.getAndIncrement();
    }

    @Override
    public int hashCode() {
        return 31 * System.identityHashCode(this.watcher) + Double.hashCode(this.Limit);
    }

    @Override
    public boolean equals(final Object object) {
        if (this == object)
            return true;
        if (!(object instanceof EnergyThreshold))
            return false;

        final EnergyThreshold other = (EnergyThreshold) object;
        return this.watcher == other.watcher && Double.compare(this.Limit, other.Limit) == 0;
    }

    @Override
    public int compareTo(final EnergyThreshold other) {
        final int limitComparison = ItemSorters.compareDouble(this.getLimit(), other.getLimit());
        if (limitComparison != 0)
            return limitComparison;

        if (this.watcher == other.watcher)
            return 0;
        if (this.watcher == null)
            return -1;
        if (other.watcher == null)
            return 1;

        return Long.compare(this.order, other.order);
    }

    public double getLimit() {
        return this.Limit;
    }

    public IEnergyWatcher getWatcher() {
        return this.watcher;
    }
}
