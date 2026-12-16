/*
 * This file is part of Applied Energistics 2.
 * Copyright (c) 2013 - 2015, AlgorithmX2, All rights reserved.
 *
 * Applied Energistics 2 is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Applied Energistics 2 is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with Applied Energistics 2.  If not, see <http://www.gnu.org/licenses/lgpl>.
 */

package appeng.util.item;

import appeng.api.storage.data.IAEItemStack;

import java.util.Iterator;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.function.Consumer;

/** Filters non-meaningful entries while preserving Iterator look-ahead and removal semantics. */
public class MeaningfulItemIterator<T extends IAEItemStack> implements Iterator<T>
{
	private final Iterator<T> parent;
	private final Consumer<T> removeAction;
	private T next;
	private T lastReturned;
	private boolean nextReady;
	private boolean canRemove;

	/**
	 * Retained for compatibility with HashBasedItemList from the bundled AE2 runtime JAR.
	 */
	public MeaningfulItemIterator(final Iterator<T> iterator)
	{
		this(iterator, ignored -> iterator.remove());
	}

	public MeaningfulItemIterator(final Iterator<T> iterator, final Consumer<T> removeAction)
	{
		this.parent = Objects.requireNonNull(iterator, "iterator");
		this.removeAction = Objects.requireNonNull(removeAction, "removeAction");
	}

	@Override
	public boolean hasNext()
	{
		if (this.nextReady)
			return true;

		while (this.parent.hasNext())
		{
			final T candidate = this.parent.next();
			if (candidate.isMeaningful())
			{
				this.next = candidate;
				this.nextReady = true;
				return true;
			}

			// Keep the item list compact as soon as an empty record is encountered.
			this.removeAction.accept(candidate);
		}

		return false;
	}

	@Override
	public T next()
	{
		if (!this.hasNext())
			throw new NoSuchElementException();

		this.lastReturned = this.next;
		this.next = null;
		this.nextReady = false;
		this.canRemove = true;
		return this.lastReturned;
	}

	@Override
	public void remove()
	{
		if (!this.canRemove)
			throw new IllegalStateException();
		this.removeAction.accept(this.lastReturned);
		this.lastReturned = null;
		this.canRemove = false;
	}
}
