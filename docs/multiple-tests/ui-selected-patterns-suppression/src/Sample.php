<?php declare(strict_types=1);

class Point
{
    public int $x = 0;
}

$point = new Point();
echo $point->y;

function greet(string $name): void
{
    echo $name;
}

greet(123);
