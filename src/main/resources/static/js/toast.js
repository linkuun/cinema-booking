const TOAST_MAX_VISIBLE = 3;

function showToast(message, type) {
    type = type || 'info';
    const isAdminTheme = !!document.querySelector('.admin-v2');
    let container = document.querySelector('.toast-container');
    if (!container) {
        container = document.createElement('div');
        container.className = 'toast-container' + (isAdminTheme ? ' toast-admin' : '');
        document.body.appendChild(container);
    }

    // Giới hạn số toast xếp chồng — nếu vượt quá, tự xoá bớt cái cũ nhất
    while (container.children.length >= TOAST_MAX_VISIBLE) {
        container.removeChild(container.firstElementChild);
    }

    const toast = document.createElement('div');
    toast.className = 'toast toast-' + type;
    toast.textContent = message;
    container.appendChild(toast);

    requestAnimationFrame(() => toast.classList.add('show'));

    setTimeout(() => {
        toast.classList.remove('show');
        setTimeout(() => toast.remove(), 350);
    }, 3500);
}

document.addEventListener('DOMContentLoaded', function () {
    document.querySelectorAll('[data-flash-success]').forEach(function (el) {
        showToast(el.getAttribute('data-flash-success'), 'success');
    });
    document.querySelectorAll('[data-flash-error]').forEach(function (el) {
        showToast(el.getAttribute('data-flash-error'), 'error');
    });
});