# Auto_ah_zAs

Mod Fabric 1.21.11 (wymaga Fabric API). Działa tylko na banansmp.pl.
Upewnij się, że regulamin serwera pozwala na automatyczne kupowanie.

## Ustawienie

1. Weź przedmiot do ręki, w takiej ilości, jaką chcesz kupować.
2. `Alt+K` → „Dodaj z ręki” → wpisz „Kup max” i „Wystaw” (np. `20m`, `25m`).
3. Jeśli przedmiot się stackuje, odłóż wzór do skrzyni.
4. Na rynku ustaw raz sortowanie od najtańszych (mod czyta tylko pierwszą stronę).

`J` start/stop. ESC albo klawisz eq też zatrzymują.

## Zabezpieczenia

- kupuje tylko ofertę zgodną z wzorem (ilość, nazwa, opis, wygląd, trwałość) i mieszczącą się w limicie
- sprawdza przedmiot w oknie potwierdzenia i cenę w oknie wystawiania
- zatrzymuje się, gdy coś się nie zgadza, i zapisuje `config/auto_ah_zas_debug.txt`
- „Limit zakupów” w GUI ogranicza liczbę zakupów na jedno włączenie
