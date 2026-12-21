// A handheld scanner types the code like a keyboard and ends with Enter. If the field lost
// focus, for example after a tap elsewhere, give it back so no scan is lost.
const field = document.querySelector('[data-scan]');
document.addEventListener('keydown', (event) => {
    const elsewhere = event.target.closest('a, button, input, summary');
    if (field && !elsewhere && event.key.length === 1 && !event.ctrlKey && !event.metaKey && !event.altKey) {
        field.focus();
    }
});
