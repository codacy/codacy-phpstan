<?php
//#Patterns: function.deprecated
//#Issue: {"severity": "Warning", "line": 14, "patternId": "function.deprecated"}

declare(strict_types=1);

/**
 * @deprecated Use newHelper() instead.
 */
function oldHelper(): void
{
}

oldHelper();
