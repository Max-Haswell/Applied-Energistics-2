package appeng.server;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class AECommandTest
{
	@Test
	public void compareToUsesCommandNames()
	{
		final AECommand first = new AECommand(null);
		final AECommand second = new AECommand(null);

		assertEquals(0, first.compareTo(first));
		assertEquals(0, first.compareTo(second));
		assertEquals(0, second.compareTo(first));
	}
}
