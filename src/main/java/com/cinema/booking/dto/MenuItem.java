package com.cinema.booking.dto;

public class MenuItem {
    private String url;
    private String label;
    private String icon;

    public MenuItem(String url, String label, String icon) {
        this.url = url;
        this.label = label;
        this.icon = icon;
    }

    public String getUrl() { return url; }
    public String getLabel() { return label; }
    public String getIcon() { return icon; }
}