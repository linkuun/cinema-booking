// Main JavaScript - Cinema Booking
document.addEventListener('DOMContentLoaded', function() {
    // Fade-in animation on scroll
    const observer = new IntersectionObserver((entries) => {
        entries.forEach(entry => {
            if (entry.isIntersecting) {
                entry.target.classList.add('fade-in-up');
                observer.unobserve(entry.target);
            }
        });
    }, { threshold: 0.1 });

    document.querySelectorAll('.movie-card, .stat-card').forEach(el => {
        el.style.opacity = '0';
        observer.observe(el);
    });
});

function formatCurrency(amount) {
    return new Intl.NumberFormat('vi-VN').format(amount) + 'đ';
}
