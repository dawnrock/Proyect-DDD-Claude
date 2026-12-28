# `gh` en las sesiones en la nube

En las sesiones de Claude Code en la nube, `gh issue …` y `gh pr …` usan GraphQL y el proxy los rechaza; solo funciona `gh api` (REST). En local valen los dos. Equivalencias (`R=repos/dawnrock/proyect-ddd-claude`):

| En local | En la nube |
| -------- | ---------- |
| `gh issue view <n>` | `gh api $R/issues/<n>` y `gh api "$R/issues/<n>/comments?per_page=100&page=1"` |
| `gh issue list` | `gh api "$R/issues?state=open&per_page=100&page=1" --jq '.[] \| select(.pull_request \| not)'` (el listado incluye las PR) |
| `gh issue create` | `gh api $R/issues -f title='…' -F body=@<archivo> -f 'labels[]=…'` |
| `gh issue comment <n> --body-file <archivo>` | `gh api $R/issues/<n>/comments -F body=@<archivo>` |
| `gh pr create` | `gh api $R/pulls -f base=Hexagonal -f head=<rama> -f title='…' -F body=@<archivo>` |
| `gh pr view <rama>` | `gh api "$R/pulls?state=open&head=dawnrock:<rama>"` |
| `gh pr checks <n>` | `gh api "$R/commits/<sha>/check-runs?per_page=100" --jq '.check_runs[] \| "\(.name) \(.status) \(.conclusion)"'` |
| `gh pr merge <n> --merge --match-head-commit <sha>` | `gh api -X PUT $R/pulls/<n>/merge -f merge_method=merge -f sha=<sha completo>` |

- `--paginate` puede cortarse en la primera página: pide `page=2`, `page=3`… hasta recibir una vacía.
- `-F body=@archivo` lee el cuerpo del archivo; con `-f` se enviaría el texto literal `@archivo`.
