# Screen architecture

Every operational screen should be composed from the same hierarchy:

`TcPage → TcPageHeader → TcSection → domain components`

## Header

Use a concise title, optional description and task actions. Actions remain aligned to the header instead of being scattered inside content.

## Content

Use sections and the 8dp rhythm. Prefer layers and dividers over decorative cards.

## Responsive

Design for Compact, Medium and Expanded widths. Reflow information before removing functionality.

## Domain components

Business-specific components such as `TcOperationCard`, `TcMovementCard`, `TcRateCard` and `MoneyDisplay` remain first-class. They must expose anatomy, states and semantics consistently with the shared primitives.
