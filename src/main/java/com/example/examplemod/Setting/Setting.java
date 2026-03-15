package com.example.examplemod.Setting;

public class Setting<T> {

    private final String name;
    private T value;
    private double minimum, maximum;
    private boolean hasMinMax = false;
    private String[] options = null;

    public Setting(String name, T value) {
        this.name  = name;
        this.value = value;
    }

    public Setting(String name, T value, double min, double max) {
        this.name    = name;
        this.value   = value;
        this.minimum = min;
        this.maximum = max;
        this.hasMinMax = true;
    }

    public Setting(String name, T value, String[] options) {
        this.name    = name;
        this.value   = value;
        this.options = options;
    }

    public String  getName()     { return name; }
    public T       getValue()    { return value; }
    public void    setValue(T v) { this.value = v; }
    public double  getMinimum()  { return minimum; }
    public double  getMaximum()  { return maximum; }
    public boolean hasMinMax()   { return hasMinMax; }
    public String[] getOptions() { return options; }
}