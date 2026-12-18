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

import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import appeng.api.networking.energy.IEnergyWatcher;
import appeng.api.networking.energy.IEnergyWatcherHost;
import appeng.me.cache.EnergyGridCache;

/**
 * Maintain my interests, and a global watch list, they should always be fully synchronized.
 */
public class EnergyWatcher implements IEnergyWatcher {

    private final EnergyGridCache gsc;
    private final IEnergyWatcherHost myObject;
    private final Map<Double, EnergyThreshold> myInterests = new HashMap<>();

    public EnergyWatcher(final EnergyGridCache cache, final IEnergyWatcherHost host) {
        this.gsc = cache;
        this.myObject = host;
    }

    public void post(final EnergyGridCache energyGridCache) {
        this.myObject.onThresholdPass(energyGridCache);
    }

    public IEnergyWatcherHost getHost() {
        return this.myObject;
    }

    @Override
    public int size() {
        return this.myInterests.size();
    }

    @Override
    public boolean isEmpty() {
        return this.myInterests.isEmpty();
    }

    @Override
    public boolean contains(final Object o) {
        return this.myInterests.containsKey(o);
    }

    @Override
    public Iterator<Double> iterator() {
        return new EnergyWatcherIterator(this.myInterests.values().iterator());
    }

    @Override
    public Object[] toArray() {
        return this.myInterests.keySet().toArray();
    }

    @Override
    public <T> T[] toArray(final T[] a) {
        return this.myInterests.keySet().toArray(a);
    }

    @Override
    public boolean add(final Double e) {
        if (this.myInterests.containsKey(e)) {
            return false;
        }

        final EnergyThreshold interest = new EnergyThreshold(e, this);
        if (!this.gsc.getInterests().add(interest)) {
            return false;
        }

        this.myInterests.put(e, interest);
        return true;
    }

    @Override
    public boolean remove(final Object o) {
        final EnergyThreshold interest = this.myInterests.remove(o);
        if (interest == null) {
            return false;
        }

        this.gsc.getInterests().remove(interest);
        return true;
    }

    @Override
    public boolean containsAll(final Collection<?> c) {
        return this.myInterests.keySet().containsAll(c);
    }

    @Override
    public boolean addAll(final Collection<? extends Double> c) {
        boolean didChange = false;

        for (final Double o : c) {
            didChange = this.add(o) || didChange;
        }

        return didChange;
    }

    @Override
    public boolean removeAll(final Collection<?> c) {
        boolean changed = false;
        final Iterator<Double> iterator = this.iterator();
        while (iterator.hasNext()) {
            if (c.contains(iterator.next())) {
                iterator.remove();
                changed = true;
            }
        }
        return changed;
    }

    @Override
    public boolean retainAll(final Collection<?> c) {
        boolean changed = false;
        final Iterator<Double> iterator = this.iterator();

        while (iterator.hasNext()) {
            if (!c.contains(iterator.next())) {
                iterator.remove();
                changed = true;
            }
        }

        return changed;
    }

    @Override
    public void clear() {
        for (final EnergyThreshold interest : this.myInterests.values()) {
            this.gsc.getInterests().remove(interest);
        }
        this.myInterests.clear();
    }

    private class EnergyWatcherIterator implements Iterator<Double> {

        private final Iterator<EnergyThreshold> interestIterator;
        private EnergyThreshold myLast;

        EnergyWatcherIterator(final Iterator<EnergyThreshold> interests) {
            this.interestIterator = interests;
        }

        @Override
        public boolean hasNext() {
            return this.interestIterator.hasNext();
        }

        @Override
        public Double next() {
            this.myLast = this.interestIterator.next();
            return this.myLast.getLimit();
        }

        @Override
        public void remove() {
            EnergyWatcher.this.gsc.getInterests().remove(this.myLast);
            this.interestIterator.remove();
        }
    }
}
