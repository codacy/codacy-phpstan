<?php declare(strict_types=1);

class Box
{
    public $items = [];

    public function add($item)
    {
        $this->items[] = $item;
    }
}
