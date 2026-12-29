const get = (id) => document.getElementById(id);
let deadline;
const tick = () => {
  const seconds = Math.max(0, Math.ceil((deadline - Date.now()) / 1000));
  get("timer").textContent = seconds
    ? "Код действует ещё " + Math.floor(seconds / 60) + ":" + String(seconds % 60).padStart(2, "0")
    : "Срок действия кода истёк";
};
setInterval(() => {
  if (deadline) tick();
}, 1000);
for (const button of document.querySelectorAll("button"))
  button.onclick = () => window.account.action(button.dataset.do);
window.account.listen(({ code, deadline: end, account, busy, message, offline, opened }) => {
  for (const item of document.querySelectorAll("section"))
    item.hidden =
      item.id !== (code ? "pending" : account ? "profile" : offline ? "offline" : "welcome");
  get("message").textContent = message || "";
  for (const item of document.querySelectorAll("section button")) item.disabled = busy;
  deadline = end;
  if (code) {
    get("code").textContent = code;
    tick();
  }
  if (account) {
    get("company").textContent = account.company
      ? "Компания · " + account.company
      : "Личный аккаунт";
    get("name").textContent = account.account;
    get("balance").textContent =
      (account.balance / 1000000).toLocaleString("ru-RU", {
        minimumFractionDigits: 4,
        maximumFractionDigits: 6,
      }) + " $";
    const left = Math.max(0, Math.floor(account.balance / account.perRequest));
    get("remaining").textContent =
      left.toLocaleString("ru-RU") +
      " × " +
      account.tokens.toLocaleString("ru-RU") +
      " токенов · без генерации";
    get("open").textContent = opened ? "Вернуться в редактор →" : "Открыть редактор →";
    get("details").textContent =
      "Ключ ••••" +
      account.suffix +
      " до " +
      new Date(account.expires * 1000).toLocaleDateString("ru-RU") +
      ". Пакеты от " +
      account.packs[0] +
      " $. Для работы с моделями подключите своего провайдера в редакторе.";
  }
});
