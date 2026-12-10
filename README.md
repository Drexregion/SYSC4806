# Mini-Shopify

A marketplace where merchants open a shop and stock it with products, and customers find shops by name
or category, browse their catalogues and fill a cart. SYSC 4806 term project, Carleton University.

**Live:** https://sysc4806-minishopify-ca-f8gnbjf3ftanhua4.mexicocentral-01.azurewebsites.net

Every merge to `main` builds and deploys itself. The deployed database is still in memory, so the site
reseeds demo data on each deploy. That is #66, and [Known gaps](#known-gaps) says why.

---

## Current state

As of 9 December 2026, Sprint 3B. Milestone 3 is due 10 December.
Status below mirrors the [project board](https://github.com/users/Drexregion/projects/2).

### Landed in Milestone 3

| # | Item | Owner | PR |
|---|------|-------|----|
| 43 | Browse and search moved onto the `ShopSummary` read model | Divine | #60 |
| 67 | Lock item stock during checkout so two checkouts cannot oversell | Iheanyi | #80 |
| 71 | UML class diagram of the models | Divine | #78 |
| 72 | Database schema diagram generated from the Hibernate schema | Bomi | #79 |

On #43, `/shops`, `/shops/search` and `/catalogue` now all read `ShopSummary`. `ShopRepository` is left
for the single shop page, which needs the write model to list each product with its price and stock.

### In review

| # | Item | Owner | PR |
|---|------|-------|----|
| 74 | This README | Divine | #81 |
| 77 | Custom error page so Whitelabel never reaches the user | Idara | #82 |

### Open

| # | Item | Owner |
|---|------|-------|
| 64 | Sign in and sign out | Rotimi |
| 65 | Purchase history: show a customer what they have bought | Idara |
| 66 | Azure PostgreSQL, prove the deployed data survives a restart | Divine |
| 68 | Integration tests for sign in, sign out and purchase history | Bomi |
| 70 | Account page: your details, your shops, your orders | Rotimi |
| 73 | UI audit, no dangling links or dead ends before the demo | Idara |
| 69, 76 | Weekly scrums, 8 and 10 December | All |

#64 blocks three of those. #65, #68 and #70 all need to know who is signed in, and today `CurrentCustomer`
stands in the first customer row in the database.

<details>
<summary><b>Milestone 2, for the record</b></summary>

| # | Item | Owner | PR |
|---|------|-------|----|
| 16 | Merchant can create a shop, routed through a command handler and an event | Iheanyi | #33 |
| 38 | `Cart` and `CartItem` domain model, at most one open cart per customer | Iheanyi | #55 |
| 39 | `postgres` profile and driver so deployed data can survive restarts | Divine | #52 |
| 40 | Add to cart from the shop and item pages | Rotimi | #56 |
| 41 | Cart page: view lines, change quantity, remove | Idara | #58 |
| 42 | Simulated checkout, writing a `Transaction` per line | Rotimi | #62 |
| 44 | `ProductAddedEvent` published and projected into the catalogue read model | Iheanyi | #54 |
| 45 | Cart and checkout writes behind command handlers | Iheanyi | #57 |
| 46 | Test isolation and async projection assertions | Bomi | #59 |
| 47 | Docker Compose for Kafka and PostgreSQL | Idara | #61 |
| 48 | `Customer.transactionHistory` dropped in favour of `Transaction` | Bomi | #53 |
| 50 | Milestone 2 README | Divine | #63 |
| | Kafka made optional behind a profile, catalogue read model added | Divine | #37 |

Every Milestone 2 issue is closed. #37 is what unblocked the deploy: before it the messaging beans were
created unconditionally and the app could not start on Azure, which is the blocker Milestone 1 closed on.
#3, the account page, was deferred for want of authentication and is superseded by #70.

</details>

### What runs end to end

What works on the deployed site today, start to finish:

1. A merchant opens a shop from the landing page and stocks it with items and services
2. The shop and its products reach browse and search through an event and the `ShopSummary` read model.
   Nothing writes the catalogue twice
3. A customer browses or searches shops, opens a shop or an item page, and adds to cart
4. The cart page lists the lines, and the customer can change a quantity or remove a line
5. Checking out refuses an empty cart, or one holding more than is in stock, naming every short item at
   once. Otherwise it writes a `TRANSACTION` row per line carrying the quantity and the price paid, takes
   the stock out, closes the cart, and publishes a `CheckoutCompletedEvent`
6. The database enforces at most one open cart per customer through a unique column, not through
   application code that could race

What is not there yet: nobody signs in, so every visitor acts as the first customer row, and no page shows
a customer what they have bought. Those are #64 and #65.

### Numbers

- 258 test methods across 36 test classes, most driving real HTTP against a real database
- 32 pull requests merged, each behind two approving reviews and a green build
- 2 pull requests open (#81, #82)
- 2 commits reached `main` without a pull request, both from repo setup on 5 and 7 November: the initial
  commit, and the deploy workflow that Azure's portal wizard pushed. Everything since has arrived through
  a pull request

---

## Before the demo

Due 10 December. Ordered by what blocks what.

| Priority | Item | Why now | Owner |
|---|------|---------|-------|
| 1 | #64, sign in and sign out | #65, #68 and #70 all wait on it, so every hour it sits costs three issues | Rotimi |
| 2 | Land #82, the custom error page | Marked down in Milestone 2, and it is written and open | Idara |
| 3 | #66, point the deployed app at Azure PostgreSQL | Without it the demo database resets on every deploy | Divine |
| 4 | #65 purchase history, #70 account page | Both open the moment #64 lands | Idara, Rotimi |
| 5 | #73, UI audit | Last, so it audits what is actually shipping | Idara |

## Known gaps

- **No authentication.** `LandingController` and `CurrentCustomer` stand in the first seller and the first
  customer in the database. Any visitor acts as those two people. This is #64, and it is the one gap that
  holds up the rest.
- **The deployed site still runs in-memory H2.** #39 merged `application-postgres.properties` and the
  PostgreSQL driver, but the deploy workflow sets no `SPRING_PROFILES_ACTIVE`, so production falls back to
  `application.properties`, which is `ddl-auto=create-drop`. Data resets on every deploy. This is #66.
- **The app moved region, and the old URL is dead.** The original app ran on Free F1 in North Central US,
  whose 60 CPU-minute daily quota it kept exhausting: the app stopped, the site returned 403, and deploys
  then failed with `Site Disabled`. Scaling that app up was impossible, because the subscription allows
  zero paid App Service instances in that region and only one free one, which was already in use. An Azure
  Policy, `Allowed resource deployment regions`, restricts this subscription to North Central US, Mexico
  Central, Denmark East, Norway East and Spain Central, so most alternatives were refused outright. The app
  now runs on Basic B1 in Mexico Central, which has no daily CPU quota. None of this is a code problem; it
  is the shape of an Azure for Students subscription.
- **Adding to a cart does not reserve stock.** A cart can still hold an item that sells out before the
  shopper checks out, and checkout then refuses the line. What can no longer happen is two checkouts
  overselling the same item: since #67, `CheckoutCommandHandler` takes a pessimistic write lock on each
  `Item` in a fixed id order before it checks stock, so the second one waits and is refused.
  `ConcurrentCheckoutTests` proves it.
- **Nothing reads the order events.** `CheckoutCompletedEvent` and `CartItemAddedEvent` are published, but
  `InProcessProjectionListener` only projects `ShopCreatedEvent` and `ProductAddedEvent`, and the Kafka
  consumer only logs the other two. No read model carries orders, so the purchase history page (#65) will
  read `TRANSACTION` directly rather than a projection.
- **No broker in production.** Azure App Service free tier cannot host Kafka. The deployed build runs with
  messaging disabled and applies events in process. The Kafka path is demonstrated locally through
  `docker-compose.yml` and the `kafka` profile, and in CI by #59's embedded broker.
- **Whitelabel error page.** `ResponseStatusException(NOT_FOUND)` in `CartController.addToCart` and in
  `ShopProductController.addProduct`, and any uncaught exception that is not an `IllegalArgumentException`,
  reach Spring's default error page. There is no `error.html`, no `@ControllerAdvice` and no
  `ErrorController` in the project. This is #77.

---

## Diagrams

Two diagrams live under [`docs/`](docs/), each committed as PNG and PDF with its Mermaid source
beside it so it can be regenerated when the model changes:

```
npx -y @mermaid-js/mermaid-cli -i docs/uml-class-diagram.mmd -o docs/uml-class-diagram.png -b white -s 3
```

| Diagram | What it shows | Files |
|---|---|---|
| Domain model | The classes in `ca.carletonu.models`: both inheritance hierarchies and the associations between Shop, Product, Cart and Transaction | [PNG](docs/uml-class-diagram.png) · [PDF](docs/uml-class-diagram.pdf) · [source](docs/uml-class-diagram.mmd) |
| Read model and events | How a command becomes an event, and how that event reaches `SHOP_SUMMARY` down either the Kafka path or the in-process path | [PNG](docs/read-model-diagram.png) · [PDF](docs/read-model-diagram.pdf) · [source](docs/read-model-diagram.mmd) |

### Domain model

The two hierarchies both use the JPA default, single table per hierarchy. `Cart` holds its lines by
composition, so deleting a cart deletes them with it. `Transaction` points at Customer, Shop and
Product and is the only record of a purchase.

![UML class diagram of the domain model](docs/uml-class-diagram.png)

### Read model and events

One path is live at a time: `InProcessProjectionListener` is profiled `!kafka`, the exact complement
of the two Kafka listeners, so an event is applied once and never twice.

![How commands become events and reach the read model](docs/read-model-diagram.png)

---

## Database schema

Generated by Hibernate from the `@Entity` classes at startup (`ddl-auto=create-drop` locally and in
production, `update` under the `postgres` profile). Both inheritance hierarchies use the JPA default,
single-table-per-hierarchy with a `DTYPE` discriminator column.

**Diagram: [docs/schema.md](docs/schema.md)**, an entity-relationship diagram generated from the tables Hibernate
creates. `SchemaDiagramTests` rewrites it and fails the build whenever it no longer matches the entities, so if you
change an entity, run the tests and commit the updated `docs/schema.md` with your change. The tables below add what
each column means.

### Write model

#### `PERSON`, from Person, Customer, Seller

| Column | Type | Notes |
|---|---|---|
| `id` | bigint | primary key, generated |
| `dtype` | varchar | discriminator: `Person`, `Customer`, `Seller` |
| `name` | varchar | |
| `email` | varchar | |
| `password` | varchar | plain text today, replaced when authentication lands |
| `phone` | varchar | |
| `address` | varchar | Customer only, null for other subtypes |

#### `PRODUCT`, from Product, Item, Service

| Column | Type | Notes |
|---|---|---|
| `id` | bigint | primary key, generated |
| `dtype` | varchar | discriminator: `Product`, `Item`, `Service` |
| `name` | varchar | |
| `description` | varchar | |
| `price` | double | |
| `quantity` | integer | Item only, inventory count |
| `product_type` | varchar | Item only |
| `duration` | integer | Service only, minutes |

#### `SHOP`

| Column | Type | Notes |
|---|---|---|
| `id` | bigint | primary key, generated |
| `name` | varchar | |
| `description` | varchar | |
| `type` | varchar | the shop's category, what search matches on |
| `seller_id` | bigint | FK to `PERSON.id` |

#### `TRANSACTION`

| Column | Type | Notes |
|---|---|---|
| `id` | bigint | primary key, generated |
| `date` | timestamp | set when the purchase is made |
| `shop_id` | bigint | FK → `SHOP.id` |
| `product_id` | bigint | FK → `PRODUCT.id` |
| `customer_id` | bigint | FK → `PERSON.id` |
| `cart_id` | bigint | the checked-out cart the purchase came from, so one order's rows can be found together; null for rows not written by checkout |
| `quantity` | integer | how many were bought; nullable so the column can be added to an existing table (#42) |
| `unit_price` | double | the price paid for one at checkout, kept even if the product's price changes later |

Checkout writes one row per cart line (#42). `TRANSACTION` is the only record of a purchase. A customer's purchase history is
`TransactionRepository.findByCustomerOrderByDateDesc(customer)`; `Customer` stores no copy of it (#48).
### `CART`

| Column | Type | Notes |
|---|---|---|
| `id` | bigint | primary key, generated |
| `customer_id` | bigint | FK to `PERSON.id`, not null |
| `status` | varchar | `OPEN` or `CHECKED_OUT` |
| `open_for_customer_id` | bigint | unique, holds the customer's id while the cart is open and null once checked out. This is what enforces at most one open cart per customer |

#### `CART_ITEM`

| Column | Type | Notes |
|---|---|---|
| `id` | bigint | primary key, generated |
| `cart_id` | bigint | FK to `CART.id`, not null |
| `product_id` | bigint | FK to `PRODUCT.id`, not null |
| `quantity` | integer | always greater than zero |

#### Join tables

| Table | Columns | From |
|---|---|---|
| `SHOP_PRODUCTS` | `shop_id`, `products_id` | `Shop.products`, unidirectional `@OneToMany`. `products_id` is unique, so a product belongs to at most one shop |
| `SHOP_CUSTOMERS` | `shop_id`, `customers_id` | `Shop.customers`, `@ManyToMany` |
| `PERSON_FAVORITE_SHOPS` | `customer_id`, `favorite_shops_id` | `Customer.favoriteShops`, `@ManyToMany`, named after `PERSON`, the table Customer shares |

`Seller.shops` is mapped by `Shop.seller` and creates no table of its own.

### Read model

Derived entirely from events. Nothing writes to these tables except `ShopSummaryProjection`, and they
carry no foreign keys back into the write model on purpose: the read side can be dropped and rebuilt by
replaying the log.

#### `SHOP_SUMMARY`

| Column | Type | Notes |
|---|---|---|
| `id` | bigint | primary key, generated |
| `shop_id` | bigint | the id of the shop this row was built from. Deliberately not a foreign key |
| `seller_id` | bigint | copied off the event |
| `name` | varchar | null until the shop-created event is applied, which is how a half built row is spotted |
| `description` | varchar | |
| `type` | varchar | |

#### `SHOP_SUMMARY_PRODUCT`

The collection table behind `ShopSummary.products`, a map of product id to kind.

| Column | Type | Notes |
|---|---|---|
| `shop_summary_id` | bigint | FK to `SHOP_SUMMARY.id` |
| `product_id` | bigint | map key. Keeping ids rather than counters is what makes product events idempotent |
| `kind` | varchar | `ITEM` or `SERVICE` |

Browse the live schema at `/h2-console` when running locally
(JDBC URL `jdbc:h2:mem:minishopify`, user `sa`, no password).

### Relationships

The [UML class diagram](docs/uml-class-diagram.png) is the same picture with attributes and
multiplicities. This sketch is the quick version.

```
Person ─┬─< Customer
        └─< Seller ──1:N── Shop ──1:N── Product        (via SHOP_PRODUCTS)
                            │
                            ├──M:N── Customer           (via SHOP_CUSTOMERS)
                            │
                            └──1:N── Transaction ──N:1── Customer
                                          │
                                          └──N:1── Product

Customer ──1:N── Cart ──1:N── CartItem ──N:1── Product   (at most one OPEN cart per customer)

Product ─┬─< Item      (quantity, productType)
         └─< Service   (duration)
```

The read model sits beside all of this rather than inside it:

```
CreateShopCommand ─> CreateShopCommandHandler ─> Shop        (write model)
                                   │
                                   └─> ShopCreatedEvent ─┐
AddProductCommand ─> AddProductCommandHandler ─> Product   │
                                   │                       │
                                   └─> ProductAddedEvent ─┤
                                                           ▼
                                             ShopSummaryProjection
                                                           │
                                                           ▼
                                        SHOP_SUMMARY + SHOP_SUMMARY_PRODUCT
                                                           │
                                                           ▼
                                               CatalogueController  (/catalogue)
```

Which listener applies the event depends on the profile. Under `kafka`, `ShopCreatedListener` and
`ProductAddedListener` read it off the broker. Without the profile those two beans do not exist, so
nothing consumes the events at all and only the startup backfill writes to the read model. #60 adds
`InProcessProjectionListener`, profiled `!kafka` as the exact complement of the other two, which takes
the event straight from Spring's publisher instead. An event is then applied once either way, and the
projection is idempotent regardless.

---

## Running it

### Requirements

- JDK 21
- Maven 3.9+
- Docker, only for Kafka and Postgres
### Locally

```bash
mvn spring-boot:run
```

Then http://localhost:8080. Seed data loads automatically when the shop table is empty.

### With Kafka and Postgres

`docker-compose.yml` runs every dependency the app can use: a Kafka broker and a PostgreSQL database.

```bash
docker compose up -d
```

Then start the app against them:

```bash
DB_URL=jdbc:postgresql://localhost:5433/minishopify DB_USER=minishopify DB_PASSWORD=minishopify \
  mvn spring-boot:run -Dspring-boot.run.profiles=kafka,postgres
```

Postgres is published on port 5433 so it does not clash with a Postgres already installed on 5432.
The database login is for local use only and is not the one Azure uses. Data is kept in the
`postgres-data` volume, so it survives restarts. To stop everything:

```bash
docker compose down
```

Add `-v` to also delete the stored data. Either profile can be used alone: `kafka` on its own keeps
H2, and `postgres` on its own runs with no messaging.

Without the `kafka` profile the messaging beans are not created and the application runs with no broker,
which is how it runs on Azure. Shops are still created, the event is simply not published. With no
profiles at all the app needs nothing from compose.

### Tests

```bash
mvn verify
```
 
---

## Architecture

| Layer | Technology |
|---|---|
| Runtime | Java 21, Spring Boot 4.1.1 |
| Web | Spring MVC, Thymeleaf, post-redirect-get |
| Persistence | Spring Data JPA, Hibernate |
| Database | H2 in memory, PostgreSQL ready behind the `postgres` profile |
| REST | Spring Data REST, base path `/api`. The read model repository is not exported |
| Write side | Commands and handlers under `ca.carletonu.cqrs` |
| Read side | `ShopSummary` projection, rebuilt from events |
| Messaging | Spring for Apache Kafka, profile `kafka`, optional at runtime |
| Build | Maven |
| CI | GitHub Actions, `mvn verify` on every push and pull request |
| Deployment | Azure App Service, Linux, OIDC federated identity |

### Packages

```
ca.carletonu
├── controllers      Landing, Shop, ShopSearch, ShopProduct, Product, Seller, Cart,
│                    Catalogue, CurrentCustomer
├── models           Person, Customer, Seller, Shop, Product, Item, Service,
│   │                Transaction, Cart, CartItem, CartStatus
│   └── repositories Spring Data repositories
├── cqrs
│   ├── commands     CreateShop, AddProduct, AddToCart, ChangeCartQuantity,
│   │                RemoveFromCart, Checkout
│   └── handlers     one handler per command, plus CheckoutResult and the
│                    not-found exceptions
├── events           ShopCreatedEvent, ProductAddedEvent, CartItemAddedEvent, ProductKind
├── messaging        KafkaProducer, KafkaConsumer, KafkaTopicConfig
├── readmodel        ShopSummary, ShopSummaryProjection, ShopSummaryRepository,
│                    ShopCreatedListener, ProductAddedListener (profile kafka),
│                    InProcessProjectionListener (profile !kafka, arrives with #60)
└── data             DemoDataSeeder
```

---

## How we work

Set out in full in [CONTRIBUTING.md](CONTRIBUTING.md).

- `main` is protected. No direct pushes
- Branches are `feat/`, `fix/`, `ci/` or `docs/`
- Every pull request needs two approving reviews and a green CI build
- Pull requests close their issue with a keyword in the **description**. A keyword in the title does
  not work, which cost us a stale board card once already
- Weekly scrum notes are kept as issues

## Team

| | Area |
|---|---|
| Divine Eyo | CI/CD, Azure deployment, read model, project board and issue hygiene |
| Iheanyi Njokuobi | Domain model, CQRS command side, events |
| Idara-Abasi Udoh | Views and templates, cart page |
| Rotimi Ajayi | Controllers, search, product creation, add to cart |
| Olasubomi Akingbade | Testing, item details page, schema fixes |

Everyone authors pull requests and reviews other people's across all areas.
