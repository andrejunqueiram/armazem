# Armazém de Ingredientes

Aplicação backend para controlar lotes em C1–C5, em Java 21/Spring Boot/H2.

## Início rápido no WSL 2

Com Docker Desktop/Engine em execução, na raiz do repositório:

```sh
docker compose up --build
```

Abra http://localhost:8080/ingredientes para acessar a API. Para encerrar, pressione `Ctrl+C` e execute `docker compose down`.

O H2 é mantido em memória: o estoque é reiniciado quando o backend é encerrado ou reiniciado. O Compose faz o build da API, sem exigir Java ou Maven instalados localmente.

## Desenvolvimento e verificações

```sh
# backend (JDK 21)
./mvnw test
./mvnw spring-boot:run

# configuração dos contêineres
docker compose config
```

## Rotas

| Método | Rota | Descrição |
| --- | --- | --- |
| POST | `/ingredientes` | Cria lote e registra entrada (201) |
| GET | `/ingredientes`, `/ingredientes/{id}` | Lotes, incluindo saldo zero |
| POST | `/ingredientes/{id}/saidas` | Retirada parcial ou total do lote |
| GET | `/ingredientes/volume` | Totais de SECO, LIQUIDO e REFRIGERADO |
| GET | `/compartimentos` | Estado dos cinco compartimentos para a tela |
| GET | `/compartimentos/disponiveis?tipo=SECO&quantidade=200` | Destinos capazes de receber a entrada |
| GET | `/compartimentos/disponiveis-para-venda?tipo=SECO` | Compartimentos com saldo positivo |
| GET | `/historico?sortBy=date&order=asc` | Movimentações ordenadas |

`sortBy` aceita `date` ou `compartimento`; `order` aceita `asc` ou `desc`. Empates são resolvidos pelo outro campo e pelo ID, para resultado determinístico. Erros retornam `application/problem+json`, com a mensagem em `detail`; regras/validação retornam 400 e recursos ausentes, 404.

Exemplo de entrada (`SECOS` também é aceito e serializado consistentemente como `SECO`):

```json
{"nome":"Farinha de trigo","tipo":"SECOS","quantidade":400,"compartimentoId":1,"responsavel":"Pedro"}
```

Exemplo de saída:

```json
{"quantidade":400,"responsavel":"Ana"}
```

## Regras e decisões

- São cinco compartimentos. Secos comportam 600 kg, líquidos 500 L e refrigerados 400 kg. A soma dos lotes positivos define a ocupação; lotes zerados continuam consultáveis.
- A API aceita até três casas decimais. `BigDecimal` e `DECIMAL(9,3)` evitam erro de ponto flutuante.
- O relógio usa `America/Sao_Paulo`. Após secos em um dia, um compartimento vazio só volta a aceitar outro tipo no dia seguinte. `GET /compartimentos` informa `restritoASecosHoje`, para que a interface não replique a regra.
- **Transação no serviço:** `EstoqueService.entrar` e `sair` são `@Transactional`; inserir/alterar saldo e `repo.registrar(...)` confirmam juntos. Uma falha no histórico desfaz o estoque.
- **Concorrência:** antes de recalcular ocupação ou saldo, o serviço chama `bloquear`, que faz `SELECT ... FOR UPDATE` na linha do compartimento. A segunda requisição concorrente só recalcula depois da primeira confirmar, impedindo ultrapassar capacidade ou retirar o mesmo saldo.
- **Consulta de disponibilidade:** `/compartimentos/disponiveis` representa o instante da consulta; a confirmação é sempre revalidada dentro da transação do backend.

## Roteiro de teste no Insomnia

Crie um ambiente com `baseUrl = http://localhost:8080`. Reinicie a aplicação antes do roteiro para começar com o H2 vazio. Guarde o `id` retornado no primeiro POST como `farinhaId` (ou copie-o para uma variável de ambiente do Insomnia).

1. `GET {{ baseUrl }}/ingredientes/volume`: retorna os três tipos, todos com total zero.
2. `GET {{ baseUrl }}/compartimentos`: retorna C1 a C5; todos vazios.
3. `POST {{ baseUrl }}/ingredientes`, com `{"nome":"Farinha","tipo":"SECOS","quantidade":400,"compartimentoId":1,"responsavel":"Pedro"}`: retorna 201. A resposta usa `"tipo":"SECO"` e fornece o `id` do lote.
4. `GET {{ baseUrl }}/ingredientes/{{ farinhaId }}`: confirma 400 no saldo.
5. `GET {{ baseUrl }}/compartimentos/disponiveis?tipo=SECO&quantidade=201`: C1 não aparece. **Não faça POST desta entrada**; ela serve apenas para verificar disponibilidade.
6. `GET {{ baseUrl }}/compartimentos/disponiveis?tipo=SECO&quantidade=200`: C1 aparece, pois capacidade exata é válida.
7. `POST {{ baseUrl }}/ingredientes/{{ farinhaId }}/saidas`, com `{"quantidade":400,"responsavel":"Ana"}`: retorna 200 e quantidade zero.
8. `GET {{ baseUrl }}/ingredientes/volume`: o total de secos retorna a zero.
9. `GET {{ baseUrl }}/compartimentos/disponiveis?tipo=LIQUIDO&quantidade=1`: C1 não aparece, pois armazenou secos hoje.
10. `POST {{ baseUrl }}/ingredientes`, com `{"nome":"Leite","tipo":"LIQUIDO","quantidade":1,"compartimentoId":1,"responsavel":"Ana"}`: retorna 400, sem criar lote nem movimento.
11. `GET {{ baseUrl }}/historico?sortBy=date&order=asc`: contém somente a ENTRADA e a SAIDA da farinha.

Para testar capacidade e mistura sem interferir em C1, use C2: primeiro registre 500 L de líquido; depois teste 0,001 L adicional (400) e 1 kg de seco no mesmo C2 (400). Para testar refrigerados, use C3 e o limite de 400 kg.

Os testes de integração cobrem capacidade exata e excesso, soma de lotes, mistura, saída parcial, bloqueio diário com relógio controlável, rollback de histórico e entradas concorrentes.
