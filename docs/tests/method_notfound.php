<?php
//#Patterns: method.notFound
//#Issue: {"severity": "Warning", "line": 15, "patternId": "method.notFound"}

declare(strict_types=1);

class Foo
{
    public function doFoo(): void
    {
    }
}

$foo = new Foo();
$foo->doBar();
